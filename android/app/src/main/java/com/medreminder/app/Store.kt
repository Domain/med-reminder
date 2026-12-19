package com.medreminder.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** 药品档案 */
data class Med(
    var id: String = "",
    var name: String = "",
    var strength: String = "",
    var form: String = "片剂",
    var purpose: String = "",
    var doseAmount: Double = 1.0,
    var doseUnit: String = "片",
    var stock: Double = 0.0,
    var lowStock: Double = 6.0,
    var expiry: String = "",
    var food: String = "饭后",
    var color: Int = 0xFF4C9AFF.toInt(),
    var notes: String = "",
    var schedType: String = "daily",
    var times: MutableList<String> = mutableListOf("08:00"),
    var weekdays: MutableList<Int> = mutableListOf(0, 1, 2, 3, 4, 5, 6),
    var intervalDays: Int = 2,
    var everyHours: Int = 8,
    var startTime: String = "08:00",
    var startDate: String = "",
    var endDate: String = "",
    var archived: Boolean = false,
    var createdAt: Long = System.currentTimeMillis()
)

/** 一次打卡记录 */
data class DoseLog(
    var id: String = "",
    var medId: String = "",
    var key: String = "",
    var plannedAt: Long = 0L,
    var takenAt: Long = 0L,
    var status: String = "taken",
    var amount: Double = 0.0,
    var source: String = "app",
    var note: String = ""
)

/** 一次去医院开药的记录 */
data class RxVisit(
    var id: String = "",
    var date: String = "",              // yyyy-MM-dd
    var hospital: String = "",
    var note: String = "",
    var createdAt: Long = System.currentTimeMillis()
) {
    fun atDate(): LocalDate? = runCatching { LocalDate.parse(date) }.getOrNull()
}

/** 由排程算出来的一次"应服剂次" */
data class Dose(val med: Med, val date: LocalDate, val time: LocalTime) {
    val key: String get() = "${med.id}|$date|${time.format(Store.TF)}"
    fun at(): LocalDateTime = LocalDateTime.of(date, time)
}

data class MedInfo(
    val need: Double,
    val daysLeft: Double,
    val expDays: Long?,
    val out: Boolean,
    val low: Boolean,
    val expiring: Boolean,
    val expired: Boolean
)

data class DayStat(val total: Int, val taken: Int, val skipped: Int, val missed: Int, val pending: Int, val upcoming: Int)

data class Stats7(val rate: Int, val taken: Int, val missed: Int, val skipped: Int, val streak: Int)

object Store {

    val TF: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    val WEEK = listOf("日", "一", "二", "三", "四", "五", "六")
    const val PREF = "medreminder_data"
    const val KEY_BROKEN = "data_broken"
    const val KEY_BROKEN_AT = "data_broken_at"

    private lateinit var prefs: SharedPreferences

    val meds = mutableListOf<Med>()
    val logs = mutableListOf<DoseLog>()
    val snoozes = mutableMapOf<String, Long>()
    /** 去医院开药的历史，按日期倒序由 sortedVisits() 提供 */
    val visits = mutableListOf<RxVisit>()

    /** 医院要求的最短开药间隔（天）。距上次开药达到此天数即视为"可以去开药了" */
    var rxIntervalDays = 28
    /** 到期时是否发一次通知提醒去开药 */
    var rxReminder = true
    /** 到期提醒是否已就最近一次开药发出过（避免同一周期重复提醒），存的是 visit.id */
    var rxDueNotifiedFor = ""

    var nagMin = 5
    var escalate = true
    var sound = true
    var vibrate = true
    var quiet = false
    var quietStart = "23:30"
    var quietEnd = "07:00"
    var catchupHours = 12

    /**
     * 隐私模式：通知栏、锁屏全屏提醒、手环镜像里都不出现药名、剂量、用法、备注，
     * 只说「该吃药了」。仓库里的数据本身不变，App 内正常显示。
     */
    var hideName = false

    /** 启动时自动向 GitHub 查询新版本（6 小时内只查一次） */
    var autoUpdate = true

    /** 界面主题：system 跟随系统 / dark 星夜 / light 晨光 */
    var theme = "system"

    /** 按当前设置解析出是否用深色；system 时读系统 uiMode */
    fun isDark(ctx: android.content.Context): Boolean = when (theme) {
        "dark" -> true
        "light" -> false
        else -> (ctx.resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    private var loaded = false

    fun init(ctx: Context) {
        if (loaded) return
        prefs = ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        // 必须先置位：load() 内部（首次播种、损坏兜底）要调用 save()，
        // 而 save() 在 loaded=false 时直接 return，否则这些状态永远落不了盘
        loaded = true
        load()
    }

    /* ---------------- 序列化 ---------------- */

    fun save() {
        if (!loaded) return
        val root = JSONObject()
        root.put("meds", JSONArray().also { arr -> meds.forEach { arr.put(medJson(it)) } })
        root.put("logs", JSONArray().also { arr -> logs.forEach { arr.put(logJson(it)) } })
        root.put("snoozes", JSONObject().also { o -> snoozes.forEach { (k, v) -> o.put(k, v) } })
        root.put("visits", JSONArray().also { arr -> visits.forEach { arr.put(visitJson(it)) } })
        root.put("rxIntervalDays", rxIntervalDays)
        root.put("rxReminder", rxReminder)
        root.put("rxDueNotifiedFor", rxDueNotifiedFor)
        root.put("nagMin", nagMin)
        root.put("escalate", escalate)
        root.put("sound", sound)
        root.put("vibrate", vibrate)
        root.put("quiet", quiet)
        root.put("quietStart", quietStart)
        root.put("quietEnd", quietEnd)
        root.put("catchupHours", catchupHours)
        root.put("hideName", hideName)
        root.put("autoUpdate", autoUpdate)
        root.put("theme", theme)
        prefs.edit().putString("data", root.toString()).apply()
    }

    private fun medJson(m: Med) = JSONObject().apply {
        put("id", m.id); put("name", m.name); put("strength", m.strength); put("form", m.form)
        put("purpose", m.purpose); put("doseAmount", m.doseAmount); put("doseUnit", m.doseUnit)
        put("stock", m.stock); put("lowStock", m.lowStock); put("expiry", m.expiry)
        put("food", m.food); put("color", m.color); put("notes", m.notes)
        put("schedType", m.schedType)
        put("times", JSONArray().also { a -> m.times.forEach { a.put(it) } })
        put("weekdays", JSONArray().also { a -> m.weekdays.forEach { a.put(it) } })
        put("intervalDays", m.intervalDays); put("everyHours", m.everyHours)
        put("startTime", m.startTime); put("startDate", m.startDate); put("endDate", m.endDate)
        put("archived", m.archived); put("createdAt", m.createdAt)
    }

    private fun logJson(l: DoseLog) = JSONObject().apply {
        put("id", l.id); put("medId", l.medId); put("key", l.key)
        put("plannedAt", l.plannedAt); put("takenAt", l.takenAt)
        put("status", l.status); put("amount", l.amount); put("source", l.source); put("note", l.note)
    }

    private fun visitJson(v: RxVisit) = JSONObject().apply {
        put("id", v.id); put("date", v.date); put("hospital", v.hospital)
        put("note", v.note); put("createdAt", v.createdAt)
    }

    private fun load() {
        val raw = prefs.getString("data", null)
        if (raw == null) { seed(); save(); return }
        val ok = runCatching { applyState(JSONObject(raw)) }.isSuccess
        if (!ok) {
            // 解析失败绝不静默覆盖：原始串先留一份，设置页可以导出抢救
            prefs.edit()
                .putString(KEY_BROKEN, raw)
                .putLong(KEY_BROKEN_AT, System.currentTimeMillis())
                .apply()
            meds.clear(); logs.clear(); snoozes.clear(); visits.clear(); seed(); save()
        }
    }

    /** 把 root 读进内存（药品 / 记录 / 推迟 / 设置）；结构异常就抛异常，由调用方决定如何兜底 */
    private fun applyState(
        root: JSONObject,
        intoMed: MutableList<Med> = meds,
        intoLog: MutableList<DoseLog> = logs,
        intoSnooze: MutableMap<String, Long> = snoozes,
        intoVisit: MutableList<RxVisit> = visits
    ) {
        intoMed.clear(); intoLog.clear(); intoSnooze.clear(); intoVisit.clear()

        val ma = root.optJSONArray("meds") ?: JSONArray()
        for (i in 0 until ma.length()) {
            val o = ma.getJSONObject(i)
            intoMed.add(Med(
                id = o.optString("id"), name = o.optString("name"),
                strength = o.optString("strength"), form = o.optString("form", "片剂"),
                purpose = o.optString("purpose"), doseAmount = o.optDouble("doseAmount", 1.0),
                doseUnit = o.optString("doseUnit", "片"), stock = o.optDouble("stock", 0.0),
                lowStock = o.optDouble("lowStock", 6.0), expiry = o.optString("expiry"),
                food = o.optString("food", "饭后"), color = o.optInt("color", 0xFF4C9AFF.toInt()),
                notes = o.optString("notes"), schedType = o.optString("schedType", "daily"),
                times = mutableListOf<String>().also { list ->
                    o.optJSONArray("times")?.let { a -> for (j in 0 until a.length()) list.add(a.getString(j)) }
                    if (list.isEmpty()) list.add("08:00")
                },
                weekdays = mutableListOf<Int>().also { list ->
                    o.optJSONArray("weekdays")?.let { a -> for (j in 0 until a.length()) list.add(a.getInt(j)) }
                },
                intervalDays = o.optInt("intervalDays", 2), everyHours = o.optInt("everyHours", 8),
                startTime = o.optString("startTime", "08:00"), startDate = o.optString("startDate"),
                endDate = o.optString("endDate"), archived = o.optBoolean("archived", false),
                createdAt = o.optLong("createdAt", System.currentTimeMillis())
            ))
        }

        val la = root.optJSONArray("logs") ?: JSONArray()
        for (i in 0 until la.length()) {
            val o = la.getJSONObject(i)
            intoLog.add(DoseLog(
                id = o.optString("id"), medId = o.optString("medId"), key = o.optString("key"),
                plannedAt = o.optLong("plannedAt"), takenAt = o.optLong("takenAt"),
                status = o.optString("status", "taken"), amount = o.optDouble("amount", 1.0),
                source = o.optString("source", "app"), note = o.optString("note")
            ))
        }

        root.optJSONObject("snoozes")?.let { o ->
            o.keys().forEach { k -> intoSnooze[k] = o.optLong(k) }
        }

        val va = root.optJSONArray("visits") ?: JSONArray()
        for (i in 0 until va.length()) {
            val o = va.getJSONObject(i)
            intoVisit.add(RxVisit(
                id = o.optString("id"), date = o.optString("date"),
                hospital = o.optString("hospital"), note = o.optString("note"),
                createdAt = o.optLong("createdAt", System.currentTimeMillis())
            ))
        }

        // 设置：新格式嵌在 settings 里，旧格式平铺在根节点，两种都认
        val st = root.optJSONObject("settings") ?: root
        nagMin = st.optInt("nagMin", nagMin)
        escalate = st.optBoolean("escalate", escalate)
        sound = st.optBoolean("sound", sound)
        vibrate = st.optBoolean("vibrate", vibrate)
        quiet = st.optBoolean("quiet", quiet)
        quietStart = st.optString("quietStart", quietStart)
        quietEnd = st.optString("quietEnd", quietEnd)
        catchupHours = st.optInt("catchupHours", catchupHours)
        hideName = st.optBoolean("hideName", hideName)
        autoUpdate = st.optBoolean("autoUpdate", autoUpdate)
        theme = st.optString("theme", theme).let { v ->
            if (v in listOf("system", "dark", "light")) v else "system"
        }
        // 开药间隔：优先 settings，其次根节点，最后默认值；限制合理范围
        val interval = if (st.has("rxIntervalDays")) st.optInt("rxIntervalDays", rxIntervalDays)
                       else root.optInt("rxIntervalDays", rxIntervalDays)
        rxIntervalDays = interval.coerceIn(1, 365)
        rxReminder = if (st.has("rxReminder")) st.optBoolean("rxReminder", rxReminder)
                     else root.optBoolean("rxReminder", rxReminder)
        rxDueNotifiedFor = if (st.has("rxDueNotifiedFor")) st.optString("rxDueNotifiedFor", rxDueNotifiedFor)
                           else root.optString("rxDueNotifiedFor", rxDueNotifiedFor)
    }

    /* ---------------- 备份 / 恢复 ---------------- */

    /** 完整备份：药品 + 记录 + 推迟 + 设置，用于换机或抢救 */
    fun exportBackup(): String {
        val root = JSONObject()
        root.put("app", "med-reminder")
        root.put("schema", 2)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("meds", JSONArray().also { arr -> meds.forEach { arr.put(medJson(it)) } })
        root.put("logs", JSONArray().also { arr -> logs.forEach { arr.put(logJson(it)) } })
        root.put("snoozes", JSONObject().also { o -> snoozes.forEach { (k, v) -> o.put(k, v) } })
        root.put("visits", JSONArray().also { arr -> visits.forEach { arr.put(visitJson(it)) } })
        root.put("settings", JSONObject().apply {
            put("nagMin", nagMin); put("escalate", escalate)
            put("sound", sound); put("vibrate", vibrate); put("quiet", quiet)
            put("quietStart", quietStart); put("quietEnd", quietEnd); put("catchupHours", catchupHours)
            put("hideName", hideName); put("autoUpdate", autoUpdate); put("theme", theme)
            put("rxIntervalDays", rxIntervalDays); put("rxReminder", rxReminder)
            put("rxDueNotifiedFor", rxDueNotifiedFor)
        })
        return root.toString(2)
    }

    /**
     * 从备份字符串恢复，覆盖当前数据。
     * 先完整解析到临时容器再落库，解析失败不会破坏现有数据。
     * @return Pair(恢复的药品数, 记录数)
     */
    fun importBackup(text: String): Pair<Int, Int> {
        val root = JSONObject(text)
        if (!root.has("meds") && !root.has("logs")) {
            throw IllegalArgumentException("不是记得吃药的备份文件")
        }
        val tm = mutableListOf<Med>()
        val tl = mutableListOf<DoseLog>()
        val ts = mutableMapOf<String, Long>()
        val tv = mutableListOf<RxVisit>()
        val oldInterval = rxIntervalDays
        val oldReminder = rxReminder
        val oldNotified = rxDueNotifiedFor
        applyState(root, tm, tl, ts, tv)
        if (tm.isEmpty() && tl.isEmpty()) {
            rxIntervalDays = oldInterval; rxReminder = oldReminder
            rxDueNotifiedFor = oldNotified   // 原子回滚
            throw IllegalArgumentException("备份里没有药品或记录")
        }
        meds.clear(); meds.addAll(tm)
        logs.clear(); logs.addAll(tl)
        snoozes.clear(); snoozes.putAll(ts)
        visits.clear(); visits.addAll(tv)
        save()
        return meds.count { !it.archived } to logs.size
    }

    fun hasBrokenBackup(): Boolean = !prefs.getString(KEY_BROKEN, null).isNullOrEmpty()

    fun brokenBackup(): String? = prefs.getString(KEY_BROKEN, null)

    fun brokenBackupAt(): Long = prefs.getLong(KEY_BROKEN_AT, 0L)

    fun forgetBrokenBackup() { prefs.edit().remove(KEY_BROKEN).remove(KEY_BROKEN_AT).apply() }

    fun exportJson(): String {
        val root = JSONObject()
        root.put("meds", JSONArray().also { arr -> meds.forEach { arr.put(medJson(it)) } })
        root.put("logs", JSONArray().also { arr -> logs.forEach { arr.put(logJson(it)) } })
        root.put("exportedAt", System.currentTimeMillis())
        return root.toString(2)
    }

    fun resetDemo() { meds.clear(); logs.clear(); snoozes.clear(); visits.clear(); seed(); save() }

    fun clearAll() { meds.clear(); logs.clear(); snoozes.clear(); visits.clear(); save() }

    /* ---------------- 演示数据 ---------------- */

    private fun seed() {
        val today = LocalDate.now()
        val hour = LocalTime.now().hour
        fun d(offset: Long) = today.plusDays(offset).toString()

        meds.add(Med(
            id = "m1", name = "二甲双胍缓释片", form = "片剂", strength = "0.5g", purpose = "控制血糖",
            doseAmount = 1.0, doseUnit = "片", stock = 14.0, lowStock = 6.0,
            expiry = d(210), food = "随餐", color = 0xFF4C9AFF.toInt(),
            notes = "整片吞服，不要掰开或咀嚼",
            schedType = "daily", times = mutableListOf("08:00", "20:00"), startDate = d(-42)
        ))
        meds.add(Med(
            id = "m2", name = "阿托伐他汀钙片", form = "片剂", strength = "20mg", purpose = "降血脂",
            doseAmount = 1.0, doseUnit = "片", stock = 3.0, lowStock = 6.0,
            expiry = d(21), food = "睡前", color = 0xFFB98CFF.toInt(),
            notes = "避免与葡萄柚汁同服",
            schedType = "daily", times = mutableListOf("21:30"), startDate = d(-96)
        ))
        meds.add(Med(
            id = "m3", name = "碳酸钙D3片", form = "片剂", strength = "600mg", purpose = "补钙",
            doseAmount = 1.0, doseUnit = "片", stock = 56.0, lowStock = 10.0,
            expiry = d(400), food = "饭后", color = 0xFF3DDC97.toInt(),
            schedType = "daily", times = mutableListOf("12:30"), startDate = d(-20)
        ))
        meds.add(Med(
            id = "m4", name = "布洛芬缓释胶囊", form = "胶囊", strength = "0.3g", purpose = "头痛时服用",
            doseAmount = 1.0, doseUnit = "粒", stock = 8.0, lowStock = 4.0,
            expiry = d(300), food = "饭后", color = 0xFFFFB020.toInt(),
            notes = "按需服用，24 小时内不超过 2 粒",
            schedType = "prn", times = mutableListOf(), startDate = d(-200)
        ))

        fun mk(medId: String, date: LocalDate, time: String, status: String, offsetMin: Long = 0, source: String = "app") {
            val at = date.atTime(parseTime(time)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            logs.add(DoseLog(
                id = UUID.randomUUID().toString().take(8), medId = medId,
                key = "$medId|$date|$time", plannedAt = at,
                takenAt = if (status == "taken") at + offsetMin * 60_000 else 0L,
                status = status, amount = if (status == "taken") 1.0 else 0.0, source = source
            ))
        }

        if (hour >= 9) mk("m1", today, "08:00", "taken", 7)
        if (hour >= 14) mk("m3", today, "12:30", "taken", 4)

        for (i in 8 downTo 1) {
            val date = today.minusDays(i.toLong())
            if (i != 5) mk("m1", date, "08:00", "taken", (4 + (i % 5) * 3).toLong())
            mk("m1", date, "20:00", if (i == 3) "skipped" else "taken", (6 + (i % 4) * 4).toLong())
            mk("m3", date, "12:30", "taken", (2 + (i % 3) * 5).toLong())
            if (i != 2) mk("m2", date, "21:30", "taken", (12 + (i % 6) * 3).toLong())
            if (i == 4) mk("m4", date, "15:20", "taken", 0, "manual")
        }
    }

    /* ---------------- 排程 ---------------- */

    private fun addDose(out: MutableList<Dose>, m: Med, date: LocalDate, t: String) {
        out.add(Dose(m, date, parseTime(t)))
    }

    fun dosesFor(date: LocalDate): List<Dose> {
        val out = mutableListOf<Dose>()
        val dateStr = date.toString()
        for (m in meds) {
            if (m.archived) continue
            if (m.startDate.isNotEmpty() && dateStr < m.startDate) continue
            if (m.endDate.isNotEmpty() && dateStr > m.endDate) continue
            when (m.schedType) {
                "prn" -> {}
                "daily" -> m.times.forEach { addDose(out, m, date, it) }
                "weekly" -> {
                    val dow = date.dayOfWeek.value % 7
                    if (m.weekdays.contains(dow)) m.times.forEach { addDose(out, m, date, it) }
                }
                "interval" -> {
                    val anchor = if (m.startDate.isNotEmpty()) LocalDate.parse(m.startDate) else date
                    val days = Duration.between(anchor.atStartOfDay(), date.atStartOfDay()).toDays()
                    if (days >= 0 && days % max(1, m.intervalDays) == 0L) m.times.forEach { addDose(out, m, date, it) }
                }
                "hourly" -> {
                    val anchor = (if (m.startDate.isNotEmpty()) LocalDate.parse(m.startDate) else date)
                        .atTime(parseTime(m.startTime))
                    val step = max(1, m.everyHours) * 3600_000L
                    val dayStart = date.atStartOfDay()
                    var t = anchor
                    if (t.isBefore(dayStart)) {
                        val gap = Duration.between(t, dayStart).toMillis()
                        val n = ceil(gap.toDouble() / step).toLong()
                        t = t.plusNanos(n * step * 1_000_000)
                    }
                    var guard = 0
                    while (t.toLocalDate() == date && guard < 64) {
                        addDose(out, m, date, t.toLocalTime().format(TF))
                        t = t.plusNanos(step * 1_000_000)
                        guard++
                    }
                }
            }
        }
        return out.sortedBy { it.at() }
    }

    fun parseTime(s: String): LocalTime =
        runCatching { LocalTime.parse(s, TF) }.getOrDefault(LocalTime.of(8, 0))

    fun logFor(key: String): DoseLog? = logs.lastOrNull { it.key == key }

    fun statusOf(dose: Dose, now: LocalDateTime = LocalDateTime.now()): String {
        val lg = logFor(dose.key)
        if (lg != null) return if (lg.status == "taken") "taken" else "skipped"
        val at = dose.at()
        if (at.isAfter(now)) return "upcoming"
        val mins = Duration.between(at, now).toMinutes()
        return if (mins <= max(1, catchupHours) * 60L) "pending" else "missed"
    }

    fun effectiveStatus(dose: Dose, now: LocalDateTime = LocalDateTime.now()): String {
        val s = statusOf(dose, now)
        if (s == "pending" && (snoozes[dose.key] ?: 0L) > System.currentTimeMillis()) return "snoozed"
        return s
    }

    fun doseByKey(key: String): Dose? {
        val parts = key.split("|")
        if (parts.size != 3) return null
        val med = meds.firstOrNull { it.id == parts[0] } ?: return null
        val date = runCatching { LocalDate.parse(parts[1]) }.getOrNull() ?: return null
        return Dose(med, date, parseTime(parts[2]))
    }

    fun pendingDoses(now: LocalDateTime = LocalDateTime.now()): List<Dose> {
        val today = now.toLocalDate()
        val out = mutableListOf<Dose>()
        for (date in listOf(today.minusDays(1), today)) {
            for (dose in dosesFor(date)) {
                if (statusOf(dose, now) != "pending") continue
                if ((snoozes[dose.key] ?: 0L) > System.currentTimeMillis()) continue
                out.add(dose)
            }
        }
        return out.sortedBy { it.at() }
    }

    fun nextDose(now: LocalDateTime = LocalDateTime.now()): Dose? {
        val today = now.toLocalDate()
        for (i in 0..7) {
            val list = dosesFor(today.plusDays(i.toLong())).filter { dose ->
                val s = statusOf(dose, now)
                s == "upcoming" || s == "pending"
            }
            if (list.isNotEmpty()) return list.first()
        }
        return null
    }

    fun nextFutureDose(now: LocalDateTime = LocalDateTime.now()): Dose? {
        val today = now.toLocalDate()
        for (i in 0..7) {
            val list = dosesFor(today.plusDays(i.toLong())).filter { it.at().isAfter(now) }
            if (list.isNotEmpty()) return list.first()
        }
        return null
    }

    /** 下一个需要响铃的时刻（含未确认剂次的重复提醒） */
    fun nextAlarmAt(now: LocalDateTime = LocalDateTime.now()): LocalDateTime? {
        val pending = pendingDoses(now)
        if (pending.isNotEmpty()) return now.plusMinutes(1)
        val n = nextDose(now) ?: return null
        return n.at()
    }

    /* ---------------- 打卡 ---------------- */

    fun take(key: String, amount: Double? = null, atMillis: Long = System.currentTimeMillis(), source: String = "app"): DoseLog? {
        val dose = doseByKey(key) ?: return null
        if (logFor(key) != null) return null
        val amt = amount ?: dose.med.doseAmount
        val log = DoseLog(
            id = UUID.randomUUID().toString().take(8), medId = dose.med.id, key = key,
            plannedAt = dose.at().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            takenAt = atMillis, status = "taken", amount = amt, source = source
        )
        logs.add(log)
        dose.med.stock = max(0.0, round1(dose.med.stock - amt))
        snoozes.remove(key)
        save()
        return log
    }

    fun skip(key: String, note: String = ""): DoseLog? {
        val dose = doseByKey(key) ?: return null
        if (logFor(key) != null) return null
        val log = DoseLog(
            id = UUID.randomUUID().toString().take(8), medId = dose.med.id, key = key,
            plannedAt = dose.at().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            takenAt = 0L, status = "skipped", amount = 0.0, source = "app", note = note
        )
        logs.add(log)
        snoozes.remove(key)
        save()
        return log
    }

    fun snoozeDose(key: String, minutes: Int) {
        snoozes[key] = System.currentTimeMillis() + minutes * 60_000L
        save()
    }

    /**
     * 推迟到期后仍要提醒的时刻（毫秒）。
     * 这是「推迟」之后唯一的唤醒依据——原先只按剂次时间排闹钟，
     * 而推迟中的剂次已被 pendingDoses 排除、剂次时间又已过去，于是永远不会再排，
     * 结果就是点完「推迟 10 分钟」之后彻底静默。
     */
    fun nextSnoozeAt(): Long? {
        val nowMs = System.currentTimeMillis()
        var best: Long? = null
        for ((k, v) in snoozes) {
            if (v <= nowMs) continue
            val dose = doseByKey(k) ?: continue
            if (statusOf(dose) != "pending") continue
            if (best == null || v < best) best = v
        }
        return best
    }

    /** 清掉已经到期的推迟记录，避免 map 无限增长 */
    fun pruneSnoozes() {
        val nowMs = System.currentTimeMillis()
        val dead = snoozes.filterValues { it <= nowMs }.keys.toList()
        if (dead.isEmpty()) return
        dead.forEach { snoozes.remove(it) }
        save()
    }

    fun undoLog(id: String): Boolean {
        val idx = logs.indexOfFirst { it.id == id }
        if (idx < 0) return false
        val lg = logs[idx]
        if (lg.status == "taken") {
            meds.firstOrNull { it.id == lg.medId }?.let { it.stock = round1(it.stock + lg.amount) }
        }
        logs.removeAt(idx)
        save()
        return true
    }

    fun manualLog(medId: String, whenMillis: Long, amount: Double, note: String = ""): DoseLog? {
        val med = meds.firstOrNull { it.id == medId } ?: return null
        val log = DoseLog(
            id = UUID.randomUUID().toString().take(8), medId = medId,
            key = "manual|" + UUID.randomUUID().toString().take(8),
            plannedAt = whenMillis, takenAt = whenMillis, status = "taken",
            amount = amount, source = "manual", note = note
        )
        logs.add(log)
        med.stock = max(0.0, round1(med.stock - amount))
        save()
        return log
    }

    /* ---------------- 药品维护 ---------------- */

    fun upsert(med: Med): Med {
        val cur = meds.firstOrNull { it.id == med.id }
        if (cur != null) {
            val idx = meds.indexOf(cur)
            meds[idx] = med
            save()
            return med
        }
        if (med.id.isEmpty()) med.id = "m" + UUID.randomUUID().toString().take(6)
        meds.add(med)
        save()
        return med
    }

    fun activeMeds(): List<Med> = meds.filter { !it.archived }

    fun getMed(id: String?): Med? = if (id == null) null else meds.firstOrNull { it.id == id }

    fun archive(id: String, v: Boolean) {
        getMed(id)?.let { it.archived = v; save() }
    }

    fun deleteMed(id: String) {
        meds.removeAll { it.id == id }
        logs.removeAll { it.medId == id }
        snoozes.keys.filter { it.startsWith("$id|") }.forEach { snoozes.remove(it) }
        save()
    }

    fun purchase(medId: String, amount: Double) {
        getMed(medId)?.let { it.stock = round1(it.stock + amount); save() }
    }

    /* ---------------- 统计 ---------------- */

    fun dailyNeed(m: Med): Double {
        val n = m.times.size
        val amt = m.doseAmount
        return when (m.schedType) {
            "prn" -> 0.0
            "daily" -> n * amt
            "weekly" -> m.weekdays.size / 7.0 * n * amt
            "interval" -> n / max(1, m.intervalDays).toDouble() * amt
            "hourly" -> 24.0 / max(1, m.everyHours) * amt
            else -> 0.0
        }
    }

    fun medInfo(m: Med): MedInfo {
        val need = dailyNeed(m)
        val left = if (need > 0) m.stock / need else Double.POSITIVE_INFINITY
        val expDays = if (m.expiry.isNotEmpty())
            runCatching {
                Duration.between(LocalDate.now().atStartOfDay(), LocalDate.parse(m.expiry).atStartOfDay()).toDays()
            }.getOrNull()
        else null
        val out = m.stock < m.doseAmount
        val low = out || m.stock <= m.lowStock || left <= 5
        return MedInfo(
            need = need, daysLeft = left, expDays = expDays, out = out, low = low,
            expiring = expDays != null && expDays in 0..30,
            expired = expDays != null && expDays < 0
        )
    }

    fun dayStats(date: LocalDate, now: LocalDateTime = LocalDateTime.now()): DayStat? {
        val doses = dosesFor(date)
        if (doses.isEmpty()) return null
        var t = 0; var s = 0; var mi = 0; var pe = 0; var up = 0
        for (d in doses) when (statusOf(d, now)) {
            "taken" -> t++
            "skipped" -> s++
            "missed" -> mi++
            "pending" -> pe++
            else -> up++
        }
        return DayStat(doses.size, t, s, mi, pe, up)
    }

    fun stats7(now: LocalDateTime = LocalDateTime.now()): Stats7 {
        val today = now.toLocalDate()
        var taken = 0; var missed = 0; var skipped = 0; var denom = 0
        for (i in 6 downTo 0) {
            val st = dayStats(today.minusDays(i.toLong()), now) ?: continue
            taken += st.taken; missed += st.missed; skipped += st.skipped
            denom += st.taken + st.missed + st.skipped
        }
        val rate = if (denom > 0) (taken * 100.0 / denom).roundToInt() else 0

        var streak = 0
        for (j in 0..59) {
            val st = dayStats(today.minusDays(j.toLong()), now)
            if (st == null) { if (j == 0) continue else break }
            val done = st.taken + st.skipped + st.missed
            if (done == 0) { if (j == 0) continue else break }
            if (st.missed > 0 || st.skipped > 0) break
            if (j == 0 && st.pending + st.upcoming > 0) continue
            streak++
        }
        return Stats7(rate, taken, missed, skipped, streak)
    }

    fun purchaseList(): List<Pair<Med, MedInfo>> = meds
        .filter { !it.archived }
        .map { it to medInfo(it) }
        .filter { it.second.low || it.second.expiring || it.second.expired }

    fun suggestQty(m: Med): Int {
        val info = medInfo(m)
        if (info.need <= 0) return 10
        return max(10, ceil(info.need * 30).toInt())
    }

    fun lastTakenToday(now: LocalDateTime = LocalDateTime.now()): DoseLog? {
        val today = now.toLocalDate()
        return logs.filter { it.status == "taken" && it.takenAt > 0 }
            .filter {
                java.time.Instant.ofEpochMilli(it.takenAt).atZone(ZoneId.systemDefault()).toLocalDate() == today
            }
            .maxByOrNull { it.takenAt }
    }

    /* ---------------- 开药记录 ---------------- */

    /** 按日期倒序的开药历史（同一天多条时按创建时间倒序） */
    fun sortedVisits(): List<RxVisit> = visits.sortedWith(
        compareByDescending<RxVisit> { it.atDate() ?: LocalDate.MIN }
            .thenByDescending { it.createdAt }
    )

    fun lastVisit(): RxVisit? = sortedVisits().firstOrNull()

    /** 距上次开药的天数；没有记录返回 null。未来日期按 0 天算 */
    fun daysSinceLastVisit(today: LocalDate = LocalDate.now()): Long? {
        val d = lastVisit()?.atDate() ?: return null
        val days = Duration.between(d.atStartOfDay(), today.atStartOfDay()).toDays()
        return max(0L, days)
    }

    /** 距上次开药是否已达到最短间隔（可去开药了） */
    fun rxDue(today: LocalDate = LocalDate.now()): Boolean {
        val days = daysSinceLastVisit(today) ?: return false
        return days >= rxIntervalDays
    }

    /** 距离可以去开药还有几天；已到期或没记录返回 0 */
    fun daysUntilDue(today: LocalDate = LocalDate.now()): Long {
        val days = daysSinceLastVisit(today) ?: return 0L
        return max(0L, rxIntervalDays.toLong() - days)
    }

    /** 新增或更新一次开药记录；返回保存后的对象 */
    fun upsertVisit(v: RxVisit): RxVisit {
        if (v.date.isEmpty()) v.date = LocalDate.now().toString()
        if (v.id.isEmpty()) v.id = "rx" + UUID.randomUUID().toString().take(8)
        val idx = visits.indexOfFirst { it.id == v.id }
        if (idx >= 0) visits[idx] = v else visits.add(v)
        // 新增/修改开药日期后，允许就新周期再次提醒
        rxDueNotifiedFor = ""
        save()
        return v
    }

    fun deleteVisit(id: String) {
        visits.removeAll { it.id == id }
        if (rxDueNotifiedFor == id) rxDueNotifiedFor = ""
        save()
    }

    fun setRxInterval(days: Int) {
        rxIntervalDays = days.coerceIn(1, 365)
        rxDueNotifiedFor = ""   // 间隔变了，重新允许提醒
        save()
    }

    fun round1(v: Double): Double = (v * 10).roundToInt() / 10.0

    fun fmtStock(v: Double): String = if (abs(v - v.toInt()) < 0.01) v.toInt().toString() else v.toString()
}
