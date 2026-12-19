package com.medreminder.app

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * 开药周期记录的回归测试：锁住备份兼容、距天数计算与到期判断。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RxVisitTest {

    private lateinit var ctx: Context

    @Before
    fun setUp() {
        ctx = RuntimeEnvironment.getApplication()
        Store.init(ctx)
        Store.meds.clear(); Store.logs.clear(); Store.snoozes.clear(); Store.visits.clear()
        Store.rxIntervalDays = 28
        Store.rxReminder = true
        Store.rxDueNotifiedFor = ""
    }

    @Test
    fun 空记录时距天数为空且未到期() {
        assertNull(Store.daysSinceLastVisit(LocalDate.of(2026, 12, 20)))
        assertFalse(Store.rxDue(LocalDate.of(2026, 12, 20)))
        assertEquals(0L, Store.daysUntilDue(LocalDate.of(2026, 12, 20)))
    }

    @Test
    fun 距天数按日期差计算() {
        Store.upsertVisit(RxVisit(date = "2026-12-01", hospital = "市一院"))
        val today = LocalDate.of(2026, 12, 20)
        assertEquals(19L, Store.daysSinceLastVisit(today))
        assertEquals(9L, Store.daysUntilDue(today))   // 28 - 19
        assertFalse(Store.rxDue(today))
    }

    @Test
    fun 达到间隔即到期() {
        Store.upsertVisit(RxVisit(date = "2026-11-22"))
        val today = LocalDate.of(2026, 12, 20)   // 28 天后
        assertEquals(28L, Store.daysSinceLastVisit(today))
        assertTrue(Store.rxDue(today))
        assertEquals(0L, Store.daysUntilDue(today))
    }

    @Test
    fun 未来日期按零天处理() {
        Store.upsertVisit(RxVisit(date = "2026-12-25"))
        assertEquals(0L, Store.daysSinceLastVisit(LocalDate.of(2026, 12, 20)))
        assertFalse(Store.rxDue(LocalDate.of(2026, 12, 20)))
    }

    @Test
    fun 历史按日期倒序取最近一次() {
        Store.upsertVisit(RxVisit(date = "2026-10-01", hospital = "老记录"))
        Store.upsertVisit(RxVisit(date = "2026-12-10", hospital = "最近"))
        Store.upsertVisit(RxVisit(date = "2026-11-05", hospital = "中间"))
        assertEquals("最近", Store.lastVisit()?.hospital)
        assertEquals("2026-12-10", Store.sortedVisits().first().date)
        assertEquals(3, Store.sortedVisits().size)
    }

    @Test
    fun 备份往返保留开药记录与设置() {
        Store.upsertVisit(RxVisit(date = "2026-12-01", hospital = "市一院", note = "28天量"))
        Store.setRxInterval(30)
        Store.rxReminder = false
        // 造一个药品，否则导入会因"没有药品或记录"被拒
        Store.upsert(Med(id = "mX", name = "测试药"))
        val json = Store.exportBackup()

        Store.visits.clear(); Store.logs.clear(); Store.meds.clear()
        Store.rxIntervalDays = 28; Store.rxReminder = true
        Store.importBackup(json)

        assertEquals(1, Store.visits.size)
        assertEquals("市一院", Store.visits.first().hospital)
        assertEquals("28天量", Store.visits.first().note)
        assertEquals(30, Store.rxIntervalDays)
        assertFalse(Store.rxReminder)
    }

    @Test
    fun 旧备份缺少开药字段时用默认值() {
        // 模拟 v2.4 及更早的备份：有药品但没有 visits / rx* 字段
        val oldJson = """{"app":"med-reminder","schema":2,"meds":[{"id":"m1","name":"旧药"}],"logs":[],"settings":{"nagMin":5}}"""
        Store.visits.clear()
        Store.rxIntervalDays = 28
        Store.rxReminder = true
        Store.importBackup(oldJson)
        assertTrue(Store.visits.isEmpty())
        assertEquals(28, Store.rxIntervalDays)
        assertTrue(Store.rxReminder)
    }
}
