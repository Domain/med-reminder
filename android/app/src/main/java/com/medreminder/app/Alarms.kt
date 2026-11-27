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
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 通知：高优先级闹钟类通知，可被小米手环镜像 */
object Notifier {

    const val CH_ALARM = "med_alarm_v3"
    const val CH_SOUND = "med_alarm_sound_v3"
    const val CH_VIB = "med_alarm_vib_v3"
    const val CH_QUIET = "med_alarm_quiet_v3"
    const val ID_DOSE = 1001
    private const val TF = "HH:mm"

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return

        fun channel(id: String, name: String, sound: Boolean, vibrate: Boolean, desc: String) {
            val ch = NotificationChannel(
                id, name,
                if (sound || vibrate) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT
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

    private fun contentIntent(ctx: Context): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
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

    private fun action(ctx: Context, action: String, key: String, label: String, code: Int): Notification.Action {
        val i = Intent(ctx, ActionReceiver::class.java).setAction(action).putExtra("key", key)
        val pi = PendingIntent.getBroadcast(
            ctx, code + key.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(ctx, R.drawable.ic_notify), label, pi).build()
    }

    fun showDose(ctx: Context, dose: Dose, count: Int) {
        ensureChannels(ctx)
        val m = dose.med
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return

        val overdue = Duration.between(dose.at(), LocalDateTime.now()).toMinutes()
        val overTxt = when {
            overdue < 1 -> "刚刚到点"
            overdue < 60 -> "已超时 $overdue 分钟"
            overdue < 1440 -> "已超时 ${overdue / 60} 小时 ${overdue % 60} 分"
            else -> "已超时 ${overdue / 1440} 天"
        }

        val big = "$overTxt\n${m.doseAmount.toInt()}${m.doseUnit} · ${m.food}" +
                if (m.notes.isNotEmpty()) "\n${m.notes}" else ""

        val channelId = when {
            Store.sound && Store.vibrate -> CH_ALARM
            Store.sound -> CH_SOUND
            Store.vibrate -> CH_VIB
            else -> CH_QUIET
        }
        val b = Notification.Builder(ctx, channelId)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("该吃药了 · ${m.name}")
            .setContentText("${dose.time.format(DateTimeFormatter.ofPattern(TF))} · ${m.doseAmount.toInt()}${m.doseUnit} · ${m.food} · $overTxt")
            .setStyle(Notification.BigTextStyle().bigText(big))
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

        try {
            nm.cancel(ID_DOSE)
            nm.notify(ID_DOSE, b.build())
        } catch (e: Exception) {
            // 通知权限被关闭时静默失败，App 内仍会显示待办
        }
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
            .setContentText(text)
            .setContentIntent(contentIntent(ctx))
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(2001, b) }
    }
}

/** 精确闹钟调度：到点闹钟 + 未确认时的重复提醒链 */
object Alarms {

    const val ACTION_DOSE = "com.medreminder.action.DOSE_ALARM"
    const val ACTION_NAG = "com.medreminder.action.NAG_ALARM"
    private const val REQ_DOSE = 100
    private const val REQ_NAG = 101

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

    /** 安排下一次到点闹钟（AlarmClock 类，最可靠，会显示闹钟图标） */
    fun scheduleNextDose(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(ctx, ACTION_DOSE, REQ_DOSE)
        val next = Store.nextFutureDose(LocalDateTime.now())
        if (next == null) {
            am.cancel(pi)
            return
        }
        var trigger = next.at().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (trigger < System.currentTimeMillis() + 1000) trigger = System.currentTimeMillis() + 3000

        val show = PendingIntent.getActivity(
            ctx, 91, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        try {
            if (canExact(ctx)) {
                am.setAlarmClock(AlarmManager.AlarmClockInfo(trigger, show), pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            }
        } catch (e: SecurityException) {
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi) }
        }
    }

    fun scheduleNag(ctx: Context, delayMs: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(ctx, ACTION_NAG, REQ_NAG)
        val trigger = System.currentTimeMillis() + delayMs
        try {
            if (canExact(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
        } catch (e: SecurityException) {
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi) }
        }
    }

    fun cancelNag(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java)?.cancel(pending(ctx, ACTION_NAG, REQ_NAG))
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

    /** 任何一次状态变化后重新对账 */
    fun reconcile(ctx: Context) {
        Store.init(ctx)
        val pending = Store.pendingDoses(LocalDateTime.now())
        Notifier.ensureChannels(ctx)
        if (pending.isEmpty()) {
            Notifier.cancel(ctx)
            cancelNag(ctx)
        } else {
            scheduleNag(ctx, 60_000L)
        }
        scheduleNextDose(ctx)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Store.init(ctx)
        val pending = Store.pendingDoses(LocalDateTime.now())
        if (pending.isEmpty()) {
            Notifier.cancel(ctx)
            Alarms.cancelNag(ctx)
            Alarms.scheduleNextDose(ctx)
            return
        }
        val dose = pending.first()
        Notifier.showDose(ctx, dose, 1)
        Alarms.scheduleNag(ctx, Alarms.nagIntervalMs(dose))
        Alarms.scheduleNextDose(ctx)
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
        Notifier.cancel(ctx)
        val pending = Store.pendingDoses(LocalDateTime.now())
        if (pending.isEmpty()) {
            Alarms.cancelNag(ctx)
        } else {
            Alarms.scheduleNag(ctx, if (intent.action == ACT_SNOOZE) 10 * 60_000L else 30_000L)
        }
        Alarms.scheduleNextDose(ctx)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Store.init(ctx)
        Alarms.reconcile(ctx)
    }
}
