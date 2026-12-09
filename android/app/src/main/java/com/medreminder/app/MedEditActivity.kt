package com.medreminder.app

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.LocalTime

class MedEditActivity : Activity() {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private var med = Med()
    private var isNew = true
    private var selColor = 0xFF4C9AFF.toInt()
    private var times = mutableListOf("08:00")
    private var weekdays = mutableSetOf(1, 2, 3, 4, 5, 6, 0)
    private var schedType = "daily"
    private var food = "饭后"

    private lateinit var root: LinearLayout
    private lateinit var timeList: LinearLayout
    private lateinit var colorRow: LinearLayout
    private lateinit var weekSection: LinearLayout
    private lateinit var intervalSection: LinearLayout
    private lateinit var hourlySection: LinearLayout
    private lateinit var timesSection: LinearLayout

    private lateinit var nameEt: EditText
    private lateinit var strengthEt: EditText
    private lateinit var purposeEt: EditText
    private lateinit var doseEt: EditText
    private lateinit var unitEt: EditText
    private lateinit var stockEt: EditText
    private lateinit var lowEt: EditText
    private lateinit var notesEt: EditText
    private lateinit var intervalEt: EditText
    private lateinit var hoursEt: EditText
    private lateinit var startDateTv: TextView
    private lateinit var endDateTv: TextView
    private lateinit var expiryTv: TextView
    private lateinit var startTimeTv: TextView
    private lateinit var typeRow: LinearLayout
    private lateinit var foodRow: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        Store.init(this)
        C.applyTheme(Store.isDark(this))
        setTheme(if (C.dark) R.style.AppTheme else R.style.AppThemeLight)
        super.onCreate(savedInstanceState)
        window.statusBarColor = C.bg
        window.navigationBarColor = C.bg
        if (Build.VERSION.SDK_INT >= 23) {
            window.decorView.systemUiVisibility =
                if (C.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }

        val id = intent.getStringExtra("id")
        Store.getMed(id)?.let {
            med = it
            isNew = false
            selColor = it.color
            times = it.times.toMutableList()
            weekdays = it.weekdays.toMutableSet()
            schedType = it.schedType
            food = it.food
        }
        if (med.startDate.isEmpty()) med.startDate = LocalDate.now().toString()

        buildUi()
    }

    private fun buildUi() {
        val rootWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C.bg)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(16), dp(10))
        }
        topBar.addView(tvView("‹", 26f, C.text2).apply {
            setPadding(dp(8), 0, dp(12), dp(2))
            setOnClickListener { finish() }
        })
        topBar.addView(tvView(if (isNew) "添加药品" else "编辑药品", 17f, C.text, true), lp(0, WRAP, 1f))
        if (!isNew) {
            topBar.addView(tvView("删除", 12.5f, C.red).apply {
                setPadding(dp(10), dp(6), dp(4), dp(6))
                setOnClickListener {
                    AlertDialog.Builder(this@MedEditActivity)
                        .setMessage("删除 ${med.name} 及其记录？")
                        .setPositiveButton("删除") { _, _ ->
                            Store.deleteMed(med.id)
                            Alarms.reconcile(this@MedEditActivity)
                            finish()
                        }
                        .setNegativeButton("取消", null).show()
                }
            })
        }
        rootWrap.addView(topBar)

        val scroll = ScrollView(this).apply { isFillViewport = true }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(4), dp(18), dp(24))
        }
        root = body
        scroll.addView(body)
        rootWrap.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        /* 基本信息 */
        groupTitle("基本信息")
        nameEt = input("例如：二甲双胍缓释片", med.name)
        body.addView(field("药品名称", nameEt))

        val r1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        strengthEt = input("0.5g", med.strength)
        purposeEt = input("控制血糖", med.purpose)
        r1.addView(field("规格", strengthEt), lp(0, WRAP, 1f))
        r1.addView(field("用途", purposeEt), lp(0, WRAP, 1f, 10, 0, 0, 0))
        body.addView(r1)

        val r2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        doseEt = inputNumeric(Store.fmtStock(med.doseAmount))
        unitEt = input("片", med.doseUnit)
        r2.addView(field("每次用量", doseEt), lp(0, WRAP, 1f))
        r2.addView(field("单位", unitEt), lp(0, WRAP, 1f, 10, 0, 0, 0))
        body.addView(r2)

        body.addView(labelView("服用时间"))
        foodRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(14))
        }
        buildFoodRow()
        body.addView(foodRow)

        /* 提醒方案 */
        groupTitle("提醒方案")
        typeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(14))
        }
        buildTypeRow()
        body.addView(typeRow)

        timesSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(labelView("提醒时间点"))
        }
        timeList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        timesSection.addView(timeList, lp(MATCH, WRAP, 0f, 0, dp(6), 0, 0))
        timesSection.addView(tvView("＋ 添加时间", 12f, C.mint).apply {
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundBg(shade(C.mint, 26), 9)
            isClickable = true
            setOnClickListener { times.add("08:00"); rebuildTimes() }
        }, lp(WRAP, WRAP, 0f, 0, 0, 0, dp(14)))
        body.addView(timesSection)

        weekSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(labelView("星期"))
        }
        val wdRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(14))
        }
        for (i in listOf(1, 2, 3, 4, 5, 6, 0)) {
            val chip = tvView(Store.WEEK[i], 12f, C.muted).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(9), 0, dp(9))
                background = roundBg(C.surface, 9, C.line)
                isClickable = true
                setOnClickListener {
                    if (weekdays.contains(i)) weekdays.remove(i) else weekdays.add(i)
                    refreshWeekChips(wdRow)
                }
            }
            wdRow.addView(chip, lp(0, WRAP, 1f, 0, 0, 5, 0))
            tagChips[chip] = i
        }
        weekSection.addView(wdRow)
        body.addView(weekSection)

        intervalSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        intervalEt = inputNumeric("${if (med.intervalDays > 1) med.intervalDays else 2}")
        intervalSection.addView(field("每隔几天服用一次", intervalEt, "例如 2 表示隔天一次"))
        body.addView(intervalSection)

        hourlySection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val hr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        hoursEt = inputNumeric("${if (med.everyHours > 1) med.everyHours else 8}")
        startTimeTv = tvView(med.startTime, 14f, C.mint, true).apply {
            setPadding(dp(12), dp(11), dp(12), dp(11))
            background = roundBg(C.surface, 10, C.line)
            isClickable = true
            setOnClickListener {
                val cur = Store.parseTime(startTimeTv.text.toString())
                TimePickerDialog(this@MedEditActivity, { _, h, m ->
                    startTimeTv.text = String.format("%02d:%02d", h, m)
                }, cur.hour, cur.minute, true).show()
            }
        }
        hr.addView(field("每几小时", hoursEt), lp(0, WRAP, 1f))
        hr.addView(field("首次时间", startTimeTv), lp(0, WRAP, 1f, 10, 0, 0, 0))
        hourlySection.addView(hr)
        body.addView(hourlySection)

        val dr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        startDateTv = dateView(med.startDate) { med.startDate = it }
        endDateTv = dateView(med.endDate) { med.endDate = it }
        dr.addView(field("开始日期", startDateTv), lp(0, WRAP, 1f))
        dr.addView(field("结束日期（可空）", endDateTv), lp(0, WRAP, 1f, 10, 0, 0, 0))
        body.addView(dr)

        /* 库存与效期 */
        groupTitle("库存与效期")
        val sr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        stockEt = inputNumeric(Store.fmtStock(med.stock))
        lowEt = inputNumeric(Store.fmtStock(med.lowStock))
        sr.addView(field("当前库存", stockEt), lp(0, WRAP, 1f))
        sr.addView(field("低库存提醒值", lowEt), lp(0, WRAP, 1f, 10, 0, 0, 0))
        body.addView(sr)
        expiryTv = dateView(med.expiry) { med.expiry = it }
        body.addView(field("有效期至", expiryTv, "临期 30 天会进入购药清单"))

        body.addView(labelView("标记颜色"))
        colorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(14))
        }
        buildColorRow()
        body.addView(colorRow)

        notesEt = input("服药注意事项", med.notes)
        body.addView(field("备注", notesEt))

        rebuildTimes()
        applySections()

        /* 底部保存 */
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(16))
            setBackgroundColor(C.bgSoft)
        }
        bottom.addView(blockBtnView("保存", C.onMint, C.mint).apply {
            setOnClickListener { save() }
        }, lp(MATCH, WRAP))
        rootWrap.addView(bottom)

        setContentView(rootWrap)
    }

    /* ---------- 动态块 ---------- */

    private val tagChips = HashMap<TextView, Int>()

    private fun refreshWeekChips(row: LinearLayout) {
        for (i in 0 until row.childCount) {
            val v = row.getChildAt(i) as TextView
            val wd = tagChips[v] ?: continue
            val on = weekdays.contains(wd)
            v.setTextColor(if (on) C.mint else C.muted)
            v.background = roundBg(if (on) shade(C.mint, 30) else C.surface, 9, if (on) shade(C.mint, 70) else C.line)
            v.setTypeface(if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT)
        }
    }

    private fun buildTypeRow() {
        typeRow.removeAllViews()
        val opts = listOf(
            "daily" to "每天", "weekly" to "每周", "interval" to "隔天",
            "hourly" to "每 N 小时", "prn" to "按需"
        )
        for ((key, label) in opts) {
            val on = schedType == key
            val v = tvView(label, 11.5f, if (on) C.onMint else C.muted).apply {
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(8), dp(4), dp(8))
                background = roundBg(if (on) C.mint else C.surface2, 9)
                isClickable = true
                setOnClickListener {
                    schedType = key
                    buildTypeRow()
                    applySections()
                }
            }
            val weight = if (key == "hourly") 1.4f else 1f
            typeRow.addView(v, lp(0, WRAP, weight, 0, 0, 5, 0))
        }
    }

    private fun buildFoodRow() {
        foodRow.removeAllViews()
        for (f in listOf("饭前", "饭后", "随餐", "空腹", "睡前", "不限")) {
            val on = food == f
            foodRow.addView(tvView(f, 11.5f, if (on) C.mint else C.muted).apply {
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(7), dp(6), dp(7))
                background = roundBg(if (on) shade(C.mint, 30) else C.surface, 9, if (on) shade(C.mint, 70) else C.line)
                isClickable = true
                setOnClickListener {
                    food = f
                    buildFoodRow()
                }
            }, lp(0, WRAP, 1f, 0, 0, 5, 0))
        }
    }

    private fun buildColorRow() {
        colorRow.removeAllViews()
        for (c in C.palette) {
            val on = c == selColor
            colorRow.addView(View(this).apply {
                background = roundBg(c, 999, if (on) C.text else Color.TRANSPARENT, if (on) 2 else 0)
                isClickable = true
                setOnClickListener { selColor = c; buildColorRow() }
            }, lp(dp(28), dp(28), 0f, 0, 0, dp(10), 0))
        }
    }

    private fun rebuildTimes() {
        timeList.removeAllViews()
        for ((idx, t) in times.withIndex()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(8))
            }
            val v = tvView(t, 14f, C.mint, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(11), dp(12), dp(11))
                background = roundBg(C.surface, 10, C.line)
                isClickable = true
                setOnClickListener {
                    val cur = Store.parseTime(times[idx])
                    TimePickerDialog(this@MedEditActivity, { _, h, m ->
                        times[idx] = String.format("%02d:%02d", h, m)
                        rebuildTimes()
                    }, cur.hour, cur.minute, true).show()
                }
            }
            row.addView(v, lp(0, WRAP, 1f))
            row.addView(tvView("×", 16f, C.muted).apply {
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = roundBg(C.surface2, 9)
                isClickable = true
                setOnClickListener {
                    if (times.size <= 1) toast("至少保留一个时间点")
                    else { times.removeAt(idx); rebuildTimes() }
                }
            }, lp(WRAP, WRAP, 0f, 8, 0, 0, 0))
            timeList.addView(row)
        }
    }

    private fun applySections() {
        timesSection.visibility = if (schedType == "prn" || schedType == "hourly") View.GONE else View.VISIBLE
        weekSection.visibility = if (schedType == "weekly") View.VISIBLE else View.GONE
        intervalSection.visibility = if (schedType == "interval") View.VISIBLE else View.GONE
        hourlySection.visibility = if (schedType == "hourly") View.VISIBLE else View.GONE
    }

    /* ---------- 保存 ---------- */

    private fun save() {
        val name = nameEt.text.toString().trim()
        if (name.isEmpty()) { toast("请填写药品名称"); return }
        if (schedType != "prn" && schedType != "hourly" && times.isEmpty()) {
            toast("至少填一个提醒时间"); return
        }
        if (schedType == "weekly" && weekdays.isEmpty()) { toast("至少选一个星期"); return }

        val m = Med(
            id = med.id,
            name = name,
            strength = strengthEt.text.toString().trim(),
            form = "片剂",
            purpose = purposeEt.text.toString().trim(),
            doseAmount = doseEt.text.toString().toDoubleOrNull()?.coerceAtLeast(0.5) ?: 1.0,
            doseUnit = unitEt.text.toString().trim().ifEmpty { "片" },
            stock = stockEt.text.toString().toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
            lowStock = lowEt.text.toString().toDoubleOrNull()?.coerceAtLeast(0.0) ?: 6.0,
            expiry = med.expiry,
            food = food,
            color = selColor,
            notes = notesEt.text.toString().trim(),
            schedType = schedType,
            times = times.toMutableList(),
            weekdays = weekdays.toMutableList(),
            intervalDays = intervalEt.text.toString().toIntOrNull()?.coerceAtLeast(2) ?: 2,
            everyHours = hoursEt.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 8,
            startTime = startTimeTv.text.toString(),
            startDate = med.startDate,
            endDate = med.endDate,
            archived = med.archived,
            createdAt = if (med.createdAt > 0) med.createdAt else System.currentTimeMillis()
        )
        Store.upsert(m)
        Alarms.reconcile(this)
        toast(if (isNew) "已添加，提醒已启动" else "已保存")
        finish()
    }

    /* ---------- 控件工厂 ---------- */

    private fun dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density).toInt()

    private fun lp(
        w: Int = WRAP, h: Int = WRAP, weight: Float = 0f,
        left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0
    ): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(w, h, weight)
        p.setMargins(dp(left), dp(top), dp(right), dp(bottom))
        return p
    }

    private fun tvView(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, size)
            setTextColor(color)
            if (bold) setTypeface(Typeface.DEFAULT_BOLD)
            includeFontPadding = false
        }

    private fun labelView(text: String): TextView = tvView(text, 11.5f, C.muted).apply {
        setPadding(0, dp(2), 0, 0)
    }

    private fun input(hint: String, value: String): EditText = EditText(this).apply {
        this.hint = hint
        setText(value)
        setTextColor(C.text)
        setHintTextColor(C.muted)
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f)
        backgroundTintList = android.content.res.ColorStateList.valueOf(C.mint)
        setPadding(0, dp(8), 0, dp(8))
    }

    private fun inputNumeric(value: String): EditText = input("", value).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
    }

    private fun field(label: String, v: View, hint: String? = null): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        c.addView(tvView(label, 11.5f, C.muted))
        c.addView(v, lp(MATCH, WRAP, 0f, 0, dp(2), 0, 0))
        if (hint != null) c.addView(tvView(hint, 10.5f, C.muted), lp(WRAP, WRAP, 0f, 0, dp(2), 0, 0))
        return c
    }

    private fun dateView(value: String, onChange: (String) -> Unit): TextView {
        val t = tvView(if (value.isEmpty()) "未设置" else value, 14f, if (value.isEmpty()) C.muted else C.text)
        t.setPadding(0, dp(11), 0, dp(11))
        t.background = roundBg(C.surface, 10, C.line)
        t.setPadding(dp(12), dp(11), dp(12), dp(11))
        t.isClickable = true
        t.setOnClickListener {
            val base = runCatching { LocalDate.parse(value) }.getOrDefault(LocalDate.now())
            DatePickerDialog(this, { _, y, mo, d ->
                val s = LocalDate.of(y, mo + 1, d).toString()
                t.text = s
                t.setTextColor(C.text)
                onChange(s)
            }, base.year, base.monthValue - 1, base.dayOfMonth).show()
            // 允许清除
            t.setOnLongClickListener {
                t.text = "未设置"
                t.setTextColor(C.muted)
                onChange("")
                true
            }
        }
        return t
    }

    private fun blockBtnView(label: String, fg: Int, bg: Int): TextView = tvView(label, 15f, fg, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(14), dp(12), dp(14))
        background = roundBg(bg, 13)
        isClickable = true
    }

    private fun groupTitle(text: String) {
        root.addView(tvView(text, 11f, C.muted).apply {
            letterSpacing = 0.1f
            setPadding(0, dp(18), 0, dp(8))
        })
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
