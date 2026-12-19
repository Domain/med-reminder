package com.medreminder.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioAttributes
import android.os.Build
import android.provider.Settings
import android.widget.RemoteViews
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 通知：高优先级闹钟类通知，可被小米手环镜像 */
object Notifier {

    // 渠道 ID 必须换新：Android 一旦创建渠道，importance 就被系统锁定，
    // 改代码里的值不会影响已安装的旧渠道。v4 让所有渠道都重新按 HIGH 创建，
    // 避免 MIUI / HyperOS 把提醒当成「静默通知」折成白色小卡片并藏掉操作按钮。
    const val CH_ALARM = "med_alarm_v4"
    const val CH_SOUND = "med_alarm_sound_v4"
    const val CH_VIB = "med_alarm_vib_v4"
    const val CH_QUIET = "med_alarm_quiet_v4"
    const val ID_DOSE = 1001
    private const val TF = "HH:mm"

    /** 最近一次通知发送失败的原因，供设置页「试一下」诊断用 */
    var lastError: String? = null
    var lastSentAt: Long = 0L

    /** 权限警告：照常发通知（系统自己会决定是否显示），但把问题记下来供诊断 */
    var permissionWarning: String? = null

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return

        fun channel(id: String, name: String, sound: Boolean, vibrate: Boolean, desc: String) {
            // 四个渠道一律 HIGH：静音只是不响铃不震动，不等于「低重要程度」。
            // 一旦落到 DEFAULT/LOW，MIUI 会把通知折进静默区，按钮就看不见了。
            val ch = NotificationChannel(
                id, name, NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = desc
                enableLights(true)
                lightColor = Color.parseColor("#3DDC97")
                enableVibration(vibrate)
                if (vibrate) vibrationPattern = longArrayOf(0, 320, 160, 320, 160, 320)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                if (sound) setSound(Settings.System.DEFAULT_NOTIFICATION_URI, attrs) else setSound(null, null)
            }
            nm.createNotificationChannel(ch)
        }
        channel(CH_ALARM, "吃药提醒", true, true, "到点提醒、未确认重复提醒")
        channel(CH_SOUND, "吃药提醒（仅声音）", true, false, "关闭震动后使用")
        channel(CH_VIB, "吃药提醒（仅震动）", false, true, "关闭声音后使用")
        channel(CH_QUIET, "吃药提醒（静音）", false, false, "声音与震动都关闭时使用")

        val info = NotificationChannel("med_info", "用药提示", NotificationManager.IMPORTANCE_LOW).apply {
            description = "库存与补货提示"
            setShowBadge(false)
        }
        nm.createNotificationChannel(info)
    }

    fun canNotify(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33) {
            return ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    /**
     * 点通知正文直接进入快捷操作面板，而不是 App 首页。
     * 部分 ROM 会折叠/隐藏通知里的 addAction 按钮，这条路径始终可用。
     */
    private fun contentIntent(ctx: Context): PendingIntent {
        val i = Intent(ctx, QuickActionActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(ctx, 90, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun fullScreenIntent(ctx: Context, key: String): PendingIntent {
        val i = Intent(ctx, NagActivity::class.java)
            .putExtra("key", key)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return PendingIntent.getActivity(
            ctx, 200 + key.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun actionPi(ctx: Context, action: String, key: String, code: Int): PendingIntent {
        val i = Intent(ctx, ActionReceiver::class.java).setAction(action).putExtra("key", key)
        return PendingIntent.getBroadcast(
            ctx, code + key.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun action(ctx: Context, action: String, key: String, label: String, code: Int): Notification.Action =
        Notification.Action.Builder(
            android.graphics.drawable.Icon.createWithResource(ctx, R.drawable.ic_notify),
            label,
            actionPi(ctx, action, key, code)
        ).build()

    fun showDose(ctx: Context, dose: Dose, count: Int): Boolean {
        ensureChannels(ctx)
        val m = dose.med
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: run {
            lastError = "拿不到 NotificationManager"
            return false
        }
        // 隐私模式：通知栏会出现在锁屏、下拉栏、手环上，这里换掉所有药品信息
        val hide = Store.hideName

        val overdue = Duration.between(dose.at(), LocalDateTime.now()).toMinutes()
        val overTxt = when {
            overdue < 1 -> "刚刚到点"
            overdue < 60 -> "已超时 $overdue 分钟"
            overdue < 1440 -> "已超时 ${overdue / 60} 小时 ${overdue % 60} 分"
            else -> "已超时 ${overdue / 1440} 天"
        }

        val title: String
        val short: String
        val big: String
        if (hide) {
            title = "该吃药了"
            short = "$overTxt · 打开 App 查看"
            big = "$overTxt\n具体药品已隐藏（隐私模式）"
        } else {
            title = "该吃药了 · ${m.name}"
            short = "${dose.time.format(DateTimeFormatter.ofPattern(TF))} · ${m.doseAmount.toInt()}${m.doseUnit} · ${m.food} · $overTxt"
            big = "$overTxt\n${m.doseAmount.toInt()}${m.doseUnit} · ${m.food}" +
                    if (m.notes.isNotEmpty()) "\n${m.notes}" else ""
        }

        val channelId = when {
            Store.sound && Store.vibrate -> CH_ALARM
            Store.sound -> CH_SOUND
            Store.vibrate -> CH_VIB
            else -> CH_QUIET
        }
        // 把按钮直接画进通知布局。MIUI / HyperOS 对闹钟类通知会隐藏 addAction，
        // 但自定义 RemoteViews 里的按钮跟着通知一起渲染，下拉栏里一定看得见。
        val rv = RemoteViews(ctx.packageName, R.layout.notification_dose).apply {
            setTextViewText(R.id.n_title, title)
            setTextViewText(R.id.n_sub, short)
            setOnClickPendingIntent(R.id.n_take, actionPi(ctx, ActionReceiver.ACT_TAKE, dose.key, 10))
            setOnClickPendingIntent(R.id.n_snooze, actionPi(ctx, ActionReceiver.ACT_SNOOZE, dose.key, 20))
            setOnClickPendingIntent(R.id.n_skip, actionPi(ctx, ActionReceiver.ACT_SKIP, dose.key, 30))
        }

        val b = Notification.Builder(ctx, channelId)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(short)
            .setStyle(Notification.BigTextStyle().bigText(big))
            .setCustomContentView(rv)
            .setCustomBigContentView(rv)
            .setCategory(Notification.CATEGORY_ALARM)
            .setPriority(Notification.PRIORITY_MAX)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(m.color)
            .setContentIntent(contentIntent(ctx))
            .setAutoCancel(false)
            .setOngoing(false)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setFullScreenIntent(fullScreenIntent(ctx, dose.key), true)
            .addAction(action(ctx, ActionReceiver.ACT_TAKE, dose.key, "已吃了", 10))
            .addAction(action(ctx, ActionReceiver.ACT_SNOOZE, dose.key, "推迟10分钟", 20))
            .addAction(action(ctx, ActionReceiver.ACT_SKIP, dose.key, "跳过", 30))

        // 权限只记录警告，不拦发送：MIUI 关掉通知开关时系统自己会静默丢掉，
        // 但测试环境和部分 ROM 会因此拿不到通知，不能由 App 提前 return。
        permissionWarning = when {
            Build.VERSION.SDK_INT >= 33 && !canNotify(ctx) -> "通知权限未授予"
            !nm.areNotificationsEnabled() -> "系统的「允许通知」总开关是关闭的"
            else -> null
        }
        return try {
            val n = b.build()
            nm.cancel(ID_DOSE)
            nm.notify(ID_DOSE, n)
            lastSentAt = System.currentTimeMillis()
            lastError = null
            true
        } catch (e: Exception) {
            lastError = "${e.javaClass.simpleName}: ${e.message}"
            false
        }
    }

    /** 给用户看的诊断文本：通知权限 + 渠道重要程度 + 最近一次发送结果 */
    fun diagnose(ctx: Context): String {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val lines = mutableListOf<String>()
        lines += "应用通知总开关：${if (nm != null && nm.areNotificationsEnabled()) "开启" else "关闭"}"
        if (Build.VERSION.SDK_INT >= 33) {
            lines += "通知权限：${if (canNotify(ctx)) "已授予" else "未授予"}"
        }
        if (nm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ids = listOf(CH_ALARM, CH_SOUND, CH_VIB, CH_QUIET)
            val cur = nm.getNotificationChannel(
                when {
                    Store.sound && Store.vibrate -> CH_ALARM
                    Store.sound -> CH_SOUND
                    Store.vibrate -> CH_VIB
                    else -> CH_QUIET
                }
            )
            val imp = when (cur?.importance) {
                NotificationManager.IMPORTANCE_NONE -> "关闭"
                NotificationManager.IMPORTANCE_MIN -> "最低"
                NotificationManager.IMPORTANCE_LOW -> "低"
                NotificationManager.IMPORTANCE_DEFAULT -> "中"
                NotificationManager.IMPORTANCE_HIGH -> "高"
                NotificationManager.IMPORTANCE_MAX -> "最高"
                else -> "不存在（尚未创建）"
            }
            lines += "当前提醒渠道（${cur?.id ?: "未创建"}）：$imp"
            lines += "渠道数：${nm.notificationChannels.count { it.id in ids }}"
        }
        permissionWarning?.let { lines += "⚠ $it（通知已提交，但系统可能不显示）" }
        lines += if (lastSentAt > 0L) {
            val t = java.time.LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(lastSentAt), ZoneId.systemDefault()
            ).format(DateTimeFormatter.ofPattern("HH:mm:ss"))
            if (lastError == null) "最近一次发送：$t 成功" else "最近一次发送：$t 失败 · $lastError"
        } else {
            lastError?.let { "最近一次发送：失败 · $it" } ?: "尚未发送过提醒"
        }
        return lines.joinToString("\n")
    }

    fun cancel(ctx: Context) {
        runCatching { ctx.getSystemService(NotificationManager::class.java)?.cancel(ID_DOSE) }
    }

    fun showLowStock(ctx: Context, text: String) {
        ensureChannels(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val b = Notification.Builder(ctx, "med_info")
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("该买药了")
            .setContentText(if (Store.hideName) "有药品库存不足，打开 App 查看" else text)
            .setContentIntent(contentIntent(ctx))
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(2001, b) }
    }

    /** 开药间隔到期提示：点击直达购药页的开药记录 */
    fun showRxDue(ctx: Context, days: Int) {
        ensureChannels(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val pi = PendingIntent.getActivity(
            ctx, 92,
            Intent(ctx, MainActivity::class.java)
                .putExtra("tab", "shop")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = Notification.Builder(ctx, "med_info")
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("可以去开药了")
            .setContentText("距上次开药已 $days 天，达到最短间隔，可安排复诊")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(2002, b) }
    }

    fun cancelRxDue(ctx: Context) {
        runCatching { ctx.getSystemService(NotificationManager::class.java)?.cancel(2002) }
    }
}

/** 精确闹钟调度：到点闹钟 + 未确认时的重复提醒链（含推迟到期） */
object Alarms {

    const val ACTION_DOSE = "com.medreminder.action.DOSE_ALARM"
    const val ACTION_NAG = "com.medreminder.action.NAG_ALARM"
    const val ACTION_RX_DUE = "com.medreminder.action.RX_DUE"
    private const val REQ_DOSE = 100
    private const val REQ_NAG = 101
    private const val REQ_NAG_BACKUP = 102
    private const val REQ_RX_DUE = 103
    private const val META = "nag_meta"

    fun canExact(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }

    fun needsExactPermission(ctx: Context): Boolean = !canExact(ctx)

    private fun pending(ctx: Context, action: String, req: Int): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            ctx, req, i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun showApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 91, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /* ---------------- 提醒记账（哪一条、上次几点响的） ---------------- */

    private fun meta(ctx: Context) = ctx.getSharedPreferences(META, Context.MODE_PRIVATE)

    fun lastNagAt(ctx: Context, key: String): Long = meta(ctx).getLong(key, 0L)

    fun markNagged(ctx: Context, key: String) {
        meta(ctx).edit().putLong(key, System.currentTimeMillis()).apply()
    }

    /** 确认（吃/推迟/跳过）后清掉记账，下次该响时立即响 */
    fun clearNagMark(ctx: Context, key: String) {
        meta(ctx).edit().remove(key).apply()
    }

    /** 是否已经到该响的时候（force 时无条件） */
    fun dueToNag(ctx: Context, dose: Dose, force: Boolean = false): Boolean {
        if (force) return true
        val last = lastNagAt(ctx, dose.key)
        if (last <= 0L) return true
        return System.currentTimeMillis() - last >= nagIntervalMs(dose) - 5_000L
    }

    /** 真正弹一次：通知 + 全屏提醒，并记下时间 */
    fun nagNow(ctx: Context, dose: Dose) {
        Notifier.showDose(ctx, dose, 1)
        markNagged(ctx, dose.key)
    }

    /**
     * 下一次该响的绝对时间（毫秒）。
     * 有待确认剂次 → 按重复间隔；只剩推迟中的 → 取最早到期时间。
     */
    fun nextNagAtMs(ctx: Context, nowMs: Long = System.currentTimeMillis()): Long? {
        val first = Store.pendingDoses(LocalDateTime.now()).firstOrNull()
        if (first != null) {
            val last = lastNagAt(ctx, first.key)
            if (last <= 0L) return nowMs + 1_000L
            return maxOf(nowMs + 5_000L, last + nagIntervalMs(first))
        }
        return Store.nextSnoozeAt()
    }

    /** 设置页展示用：下一次唤醒时刻 */
    fun nextWakeAtMs(ctx: Context): Long? {
        val nowMs = System.currentTimeMillis()
        val doseAt = Store.nextFutureDose(LocalDateTime.now())
            ?.at()?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
        return listOfNotNull(doseAt, nextNagAtMs(ctx, nowMs)).minOrNull()
    }

    /* ---------------- 开药到期提醒 ---------------- */

    /** 开药到期的绝对时刻：上次开药日期 + 间隔天数，当天 09:00。没有记录返回 null */
    fun rxDueAtMs(): Long? {
        val last = Store.lastVisit()?.atDate() ?: return null
        val at = last.plusDays(Store.rxIntervalDays.toLong()).atTime(9, 0)
        return at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    /** 到点或打开 App 时调用：若已到期且本周期没提醒过，发一次通知并记账 */
    fun checkRxDue(ctx: Context) {
        if (!Store.rxReminder) return
        val last = Store.lastVisit() ?: return
        if (!Store.rxDue()) return
        if (Store.rxDueNotifiedFor == last.id) return
        val days = Store.daysSinceLastVisit() ?: return
        Notifier.showRxDue(ctx, days.toInt())
        Store.rxDueNotifiedFor = last.id
        Store.save()
    }

    /* ---------------- 排程 ---------------- */

    private fun setWake(ctx: Context, action: String, req: Int, triggerMs: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(ctx, action, req)
        val at = maxOf(triggerMs, System.currentTimeMillis() + 1_000L)
        try {
            // 用 AlarmClock 而非 setExactAndAllowWhileIdle：
            // Doze 下后者每个 app 只能约 9 分钟响一次，3/5 分钟级的重复提醒会被系统拉长甚至丢掉；
            // AlarmClock 不受该限制，MIUI 也按闹钟对待，存活率高得多。
            if (canExact(ctx)) {
                am.setAlarmClock(AlarmManager.AlarmClockInfo(at, showApp(ctx)), pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
        }
    }

    /** 一次性重排两种唤醒：到点剂次 + 未确认 / 推迟到期 */
    fun scheduleWake(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val nowMs = System.currentTimeMillis()

        val nextDoseAt = Store.nextFutureDose(LocalDateTime.now())
            ?.at()?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
        if (nextDoseAt == null) {
            am.cancel(pending(ctx, ACTION_DOSE, REQ_DOSE))
        } else {
            setWake(ctx, ACTION_DOSE, REQ_DOSE, nextDoseAt)
        }

        val nagAt = nextNagAtMs(ctx, nowMs)
        if (nagAt == null) {
            cancelNag(ctx)
        } else {
            setWake(ctx, ACTION_NAG, REQ_NAG, nagAt)
            // 兜底：90 秒后再醒一次，主闹钟若被系统丢掉还有这一跳接上（幂等，不会重复打扰）
            setWake(ctx, ACTION_NAG, REQ_NAG_BACKUP, nagAt + 90_000L)
        }

        // 开药到期提醒：一次性闹钟，到点响；已到期但没提醒过则立即补一次
        val rxAt = if (Store.rxReminder) rxDueAtMs() else null
        if (rxAt == null || !Store.rxReminder) {
            runCatching {
                ctx.getSystemService(AlarmManager::class.java)?.cancel(pending(ctx, ACTION_RX_DUE, REQ_RX_DUE))
            }
        } else if (rxAt <= nowMs) {
            checkRxDue(ctx)
        } else {
            setWake(ctx, ACTION_RX_DUE, REQ_RX_DUE, rxAt)
        }
    }

    /** 兼容旧调用名 */
    fun scheduleNextDose(ctx: Context) = scheduleWake(ctx)

    fun cancelNag(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pending(ctx, ACTION_NAG, REQ_NAG))
        am.cancel(pending(ctx, ACTION_NAG, REQ_NAG_BACKUP))
    }

    /** 未确认时的提醒间隔：基础间隔，超时越久越密，免打扰时段放慢 */
    fun nagIntervalMs(dose: Dose): Long {
        var base = maxOf(1, Store.nagMin) * 60_000L
        if (Store.escalate) {
            val overdue = Duration.between(dose.at(), LocalDateTime.now()).toMinutes()
            if (overdue > 60) base = minOf(base, 2 * 60_000L)
            else if (overdue > 15) base = minOf(base, 3 * 60_000L)
        }
        if (inQuietHours()) base *= 4
        return base
    }

    fun inQuietHours(): Boolean {
        if (!Store.quiet) return false
        val now = LocalTime.now()
        val s = Store.parseTime(Store.quietStart)
        val e = Store.parseTime(Store.quietEnd)
        return if (s <= e) !now.isBefore(s) && now.isBefore(e)
        else !now.isBefore(s) || now.isBefore(e)
    }

    /**
     * 任何一次状态变化后对账：只重排，不主动弹，避免每次开 App 都响。
     * 若某条待办从未记过提醒时间（比如闹钟被系统拦了），这里补记一次，
     * 让下一跳按间隔走，而不是立刻弹出来打扰正在看 App 的人。
     */
    fun reconcile(ctx: Context) {
        Store.init(ctx)
        Store.pruneSnoozes()
        Notifier.ensureChannels(ctx)
        val pending = Store.pendingDoses(LocalDateTime.now())
        if (pending.isEmpty()) {
            Notifier.cancel(ctx)
        } else {
            val first = pending.first()
            if (lastNagAt(ctx, first.key) <= 0L) markNagged(ctx, first.key)
        }
        checkRxDue(ctx)
        scheduleWake(ctx)
    }
}

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(ctx: Context, intent: Intent) {
        Store.init(ctx)
        Store.pruneSnoozes()
        // 开药到期提醒是独立的一跳，与吃药剂次无关，先处理
        if (intent.action == Alarms.ACTION_RX_DUE) {
            Alarms.checkRxDue(ctx)
            Alarms.scheduleWake(ctx)
            return
        }
        val pending = Store.pendingDoses(LocalDateTime.now())
        if (pending.isEmpty()) {
            Notifier.cancel(ctx)
            Alarms.cancelNag(ctx)
            Alarms.scheduleWake(ctx)
            return
        }
        val dose = pending.first()
        // 幂等：不到间隔就只重排，不重复打扰（主闹钟与兜底闹钟会各来一次）
        if (Alarms.dueToNag(ctx, dose)) Alarms.nagNow(ctx, dose)
        Alarms.scheduleWake(ctx)
    }
}

class ActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACT_TAKE = "com.medreminder.action.TAKE"
        const val ACT_SNOOZE = "com.medreminder.action.SNOOZE"
        const val ACT_SKIP = "com.medreminder.action.SKIP"
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        Store.init(ctx)
        val key = intent.getStringExtra("key") ?: return
        when (intent.action) {
            ACT_TAKE -> Store.take(key, source = "notification")
            ACT_SNOOZE -> Store.snoozeDose(key, 10)
            ACT_SKIP -> Store.skip(key, "通知栏跳过")
        }
        Alarms.clearNagMark(ctx, key)
        Notifier.cancel(ctx)
        Alarms.reconcile(ctx)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Store.init(ctx)
        Alarms.reconcile(ctx)
    }
}
