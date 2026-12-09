package com.medreminder.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 提醒调度的回归测试。
 *
 * 这里锁住的是线上踩过的两个真实故障：
 *   1. 点「推迟 10 分钟」之后彻底静默 —— 推迟中的剂次被 pendingDoses 排除、剂次时间又已成过去，
 *      于是没有任何唤醒被排上；
 *   2. 提醒只响一次 —— 重复提醒链没能自我续期。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderScheduleTest {

    private lateinit var ctx: Context

    @Before
    fun setUp() {
        ctx = RuntimeEnvironment.getApplication()
        Store.init(ctx)
        Store.meds.clear()
        Store.logs.clear()
        Store.snoozes.clear()
        Store.nagMin = 5
        Store.escalate = true
        Store.quiet = false
        Store.hideName = false
        // 清掉上一次测试留下的闹钟，避免互相干扰
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        shadowOf(am).scheduledAlarms.map { it.operation }.forEach { am.cancel(it) }
    }

    /** 造一条刚刚过去几分钟的剂次，保证它处于 pending */
    private fun dueDose(): Dose {
        val now = LocalDateTime.now()
        val sinceMidnight = now.toLocalTime().toSecondOfDay() / 60L
        val ago = minOf(10L, sinceMidnight - 2)          // 避免跨零点
        val hhmm = now.minusMinutes(ago).format(DateTimeFormatter.ofPattern("HH:mm"))
        Store.upsert(
            Med(
                name = "测试药",
                doseAmount = 1.0,
                stock = 20.0,
                schedType = "daily",
                times = mutableListOf(hhmm),
                startDate = LocalDate.now().minusDays(1).toString()
            )
        )
        val dose = Store.pendingDoses().firstOrNull()
        assertNotNull("构造失败：应有一条待服剂次", dose)
        return dose!!
    }

    private fun scheduledTriggers(): List<Long> {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return shadowOf(am).scheduledAlarms.map { it.triggerAtTime }
    }

    private fun hasTriggerNear(target: Long, toleranceMs: Long = 10_000): Boolean =
        scheduledTriggers().any { Math.abs(it - target) <= toleranceMs }

    @Test
    fun `推迟后必须仍在推迟到期时醒来`() {
        val dose = dueDose()
        val now = System.currentTimeMillis()

        Store.snoozeDose(dose.key, 10)

        assertTrue("推迟中不应再算待办", Store.pendingDoses().isEmpty())
        val snoozeAt = Store.nextSnoozeAt()
        assertNotNull("推迟到期时间必须能算出来", snoozeAt)
        assertTrue(
            "推迟到期时间应约为 10 分钟后，实际=$snoozeAt",
            Math.abs(snoozeAt!! - (now + 10 * 60_000L)) <= 5_000
        )

        Alarms.reconcile(ctx)

        assertTrue(
            "推迟到期时必须有唤醒，实际闹钟=${scheduledTriggers()}",
            hasTriggerNear(now + 10 * 60_000L, 60_000)
        )
    }

    @Test
    fun `未确认时提醒链按间隔自我续期`() {
        val dose = dueDose()
        Alarms.nagNow(ctx, dose)

        assertFalse("刚响过不应立刻再响", Alarms.dueToNag(ctx, dose))

        Alarms.scheduleWake(ctx)
        val expect = System.currentTimeMillis() + Store.nagMin * 60_000L
        assertTrue(
            "应排下一跳提醒，实际闹钟=${scheduledTriggers()}",
            hasTriggerNear(expect, 15_000)
        )
    }

    @Test
    fun `推迟到期后重新变成待办并可立即提醒`() {
        val dose = dueDose()
        Store.snoozeDose(dose.key, 0)   // 立即到期的推迟
        Store.pruneSnoozes()

        assertEquals("推迟到期后应重新算待办", 1, Store.pendingDoses().size)

        val nagAt = Alarms.nextNagAtMs(ctx)
        assertNotNull(nagAt)
        assertTrue("到期后应马上提醒", nagAt!! - System.currentTimeMillis() <= 3_000)
    }

    @Test
    fun `点已吃了之后不再有任何提醒`() {
        val dose = dueDose()
        Alarms.nagNow(ctx, dose)
        Store.take(dose.key, source = "test")

        Alarms.reconcile(ctx)

        assertNull("已确认后没有推迟到期", Store.nextSnoozeAt())
        assertTrue("已确认后没有待办", Store.pendingDoses().isEmpty())
        val now = System.currentTimeMillis()
        assertFalse(
            "已确认后 20 分钟内不应再有唤醒，实际闹钟=${scheduledTriggers()}",
            scheduledTriggers().any { it in (now - 1_000)..(now + 20 * 60_000) }
        )
    }

    /* ---------------- 隐私模式 ---------------- */

    @Test
    fun `隐私模式开启后通知里不出现药名`() {
        val dose = dueDose()                    // 药名固定为「测试药」
        Store.hideName = true

        Notifier.showDose(ctx, dose, 1)

        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val n = shadowOf(nm).allNotifications.lastOrNull()
        assertNotNull("隐私模式下仍应发出提醒", n)

        fun extra(key: String): String =
            n!!.extras.getCharSequence(key)?.toString().orEmpty()

        val title = extra(Notification.EXTRA_TITLE)
        val text = extra(Notification.EXTRA_TEXT)
        val big = extra(Notification.EXTRA_BIG_TEXT)

        assertTrue("标题应保留「该吃药了」，实际=$title", title.contains("该吃药"))
        assertFalse("标题不能带药名，实际=$title", title.contains("测试药"))
        assertFalse("正文不能带药名，实际=$text", text.contains("测试药"))
        assertFalse("展开正文不能带药名，实际=$big", big.contains("测试药"))
    }

    /**
     * 设置必须随备份一起走：备份 → 清空 → 恢复，开关不能丢。
     * 这里走 exportBackup / importBackup 而不是直接读 SharedPreferences ——
     * Store 是单例且 prefs 只在首次 init 时绑定，Robolectric 的每个用例数据目录是独立的，
     * 直接读 prefs 拿到的是空文件，测不出真实行为。
     */
    @Test
    fun `隐私模式设置能随备份写出并读回`() {
        dueDose()                  // importBackup 要求备份里至少有一条药品或记录
        Store.hideName = true
        val backup = Store.exportBackup()
        assertTrue(
            "备份里应带 hideName=true，实际=$backup",
            Regex("\"hideName\"\\s*:\\s*true").containsMatchIn(backup)
        )

        Store.hideName = false
        Store.importBackup(backup)
        assertTrue("恢复备份后隐私模式应保持开启", Store.hideName)
    }

    @Test
    fun `界面主题能随备份写出并读回，且明暗解析正确`() {
        dueDose()                  // importBackup 要求备份里至少有一条药品
        Store.theme = "light"
        val backup = Store.exportBackup()
        assertTrue("备份里应带 theme=light", Regex("\"theme\"\\s*:\\s*\"light\"").containsMatchIn(backup))
        assertFalse("light 应解析为非深色", Store.isDark(ctx))

        Store.theme = "system"
        Store.importBackup(backup)
        assertEquals("恢复备份后主题应保持 light", "light", Store.theme)

        Store.theme = "dark"
        assertTrue("dark 应解析为深色", Store.isDark(ctx))
    }
}
