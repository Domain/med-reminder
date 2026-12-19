package com.medreminder.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

class MainActivity : Activity() {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private lateinit var content: LinearLayout
    private lateinit var navBar: LinearLayout
    private lateinit var scroller: ScrollView

    private val REQ_EXPORT = 9001
    private val REQ_IMPORT = 9002

    private var tab = "today"
    private var month: YearMonth = YearMonth.now()
    private var selDay: LocalDate = LocalDate.now()
    private var calMode = "month"   // month 月历 / week 周历

    private val ticker = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            render()
            ticker.postDelayed(this, 30_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Store.init(this)
        C.applyTheme(Store.isDark(this))
        setTheme(if (C.dark) R.style.AppTheme else R.style.AppThemeLight)
        super.onCreate(savedInstanceState)
        Notifier.ensureChannels(this)
        window.statusBarColor = C.bg
        window.navigationBarColor = C.bg
        if (Build.VERSION.SDK_INT >= 23) {
            window.decorView.systemUiVisibility =
                if (C.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        intent.getStringExtra("tab")?.let { if (it in listOf("today", "meds", "logs", "shop", "settings")) tab = it }
        buildRoot()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 11)
        }
        // 启动后静默查一次更新（6 小时内只查一次），不阻塞首屏
        ticker.postDelayed({
            if (!isFinishing && !isDestroyed) autoCheckUpdate()
        }, 2_500L)
    }

    override fun onResume() {
        super.onResume()
        Store.init(this)
        render()
        Alarms.reconcile(this)
        ticker.removeCallbacks(tick)
        ticker.postDelayed(tick, 30_000)
    }

    override fun onPause() {
        super.onPause()
        ticker.removeCallbacks(tick)
    }

    private fun buildRoot() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C.bg)
        }
        scroller = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(28))
        }
        scroller.addView(content)
        navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(C.bgSoft)
            setPadding(dp(6), dp(8), dp(6), dp(8))
        }
        root.addView(scroller, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(vline(C.line), LinearLayout.LayoutParams(MATCH, dp(1)))
        root.addView(navBar, LinearLayout.LayoutParams(MATCH, dp(64)))
        setContentView(root)
    }

    /* ======================= 渲染 ======================= */

    private fun render() {
        if (!::content.isInitialized) return
        val y = if (::scroller.isInitialized) scroller.scrollY else 0
        content.removeAllViews()
        when (tab) {
            "today" -> buildToday()
            "meds" -> buildMeds()
            "logs" -> buildLogs()
            "shop" -> buildShop()
            "settings" -> buildSettings()
        }
        buildNav()
        scroller.post { scroller.scrollTo(0, y) }
    }

    private fun buildNav() {
        navBar.removeAllViews()
        val items = listOf(
            Triple("today", R.drawable.ic_tab_today, "今天"),
            Triple("meds", R.drawable.ic_tab_meds, "药品"),
            Triple("logs", R.drawable.ic_tab_logs, "记录"),
            Triple("shop", R.drawable.ic_tab_shop, "购药"),
            Triple("settings", R.drawable.ic_tab_settings, "我的")
        )
        val pending = Store.pendingDoses().size
        for ((id, icon, label) in items) {
            val on = tab == id
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
            }
            // 选中态顶部指示条
            item.addView(View(this).apply {
                background = if (on) roundBg(C.mint, 999) else roundBg(Color.TRANSPARENT, 999)
            }, lp(dp(20), dp(3), 0f, 0, 0, 0, 4))
            val img = ImageView(this).apply {
                setImageResource(icon)
                setColorFilter(if (on) C.mint else C.muted)
                layoutParams = LinearLayout.LayoutParams(dp(21), dp(21))
            }
            item.addView(img)
            val labelRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            labelRow.addView(tv(label, 10.5f, if (on) C.mint else C.muted, on))
            if (id == "today" && pending > 0) {
                labelRow.addView(tv("$pending", 9f, Color.WHITE, true).apply {
                    setPadding(dp(4), 0, dp(4), 0)
                    background = roundBg(C.red, 999)
                }, lp(WRAP, WRAP, 0f, 4, 0, 0, 0))
            }
            item.addView(labelRow, lp(WRAP, WRAP, 0f, 0, 3, 0, 0))
            item.layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f)
            item.setOnClickListener { tab = id; render(); scroller.scrollTo(0, 0) }
            navBar.addView(item)
        }
    }

    /* ======================= 今天 ======================= */

    private fun buildToday() {
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val doses = Store.dosesFor(today)
        val st = Store.dayStats(today, now) ?: DayStat(0, 0, 0, 0, 0, 0)
        val pending = Store.pendingDoses(now)
        val next = Store.nextDose(now)
        val s7 = Store.stats7(now)

        header(
            "${today.monthValue}月${today.dayOfMonth}日 · 周${Store.WEEK[today.dayOfWeek.value % 7]}",
            greeting(), "今天也要好好照顾自己",
            avatar = "D"
        )

        /* 进度主卡：圆环 + 已完成 + 进度条 + 下次提醒 */
        val hero = card(18).apply { setPadding(dp(16), dp(17), dp(16), dp(17)) }
        val hr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val pct = if (st.total > 0) st.taken * 100 / st.total else 0
        val ringSize = 92
        val ringBox = FrameLayout(this)
        ringBox.addView(
            RingView(this).apply { progress = pct / 100f },
            FrameLayout.LayoutParams(dp(ringSize), dp(ringSize))
        )
        val center = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        center.addView(
            tv("$pct%", 23f, C.text, true).apply {
                gravity = Gravity.CENTER
                isSingleLine = true
                setAutoSizeTextTypeUniformWithConfiguration(
                    13, 23, 1, android.util.TypedValue.COMPLEX_UNIT_SP
                )
                layoutParams = LinearLayout.LayoutParams(dp(64), WRAP)
            }
        )
        center.addView(tv("今日进度", 10f, C.muted), lp(WRAP, WRAP, 0f, 0, 3, 0, 0))
        ringBox.addView(center, FrameLayout.LayoutParams(dp(ringSize), dp(ringSize)))
        hr.addView(ringBox)

        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        info.addView(tv("今日用药", 11f, C.muted).apply { letterSpacing = 0.4f })
        val done = tv("", 17f, C.text, true)
        done.text = buildSpannable("已完成 ", "${st.taken} / ${st.total}", C.mint)
        info.addView(done, lp(WRAP, WRAP, 0f, 0, 4, 0, 0))
        val bar = FrameLayout(this).apply {
            background = roundBg(C.surface2, 999)
            layoutParams = lp(MATCH, dp(6), 0f, 0, 11, 0, 0)
        }
        bar.addView(View(this).apply { background = roundBg(C.mint, 999) }, FrameLayout.LayoutParams(MATCH, dp(6)))
        bar.post {
            val w = (bar.width * (pct / 100f)).toInt()
            if (bar.childCount > 0) {
                val f = bar.getChildAt(0).layoutParams
                f.width = w
                bar.getChildAt(0).layoutParams = f
            }
        }
        info.addView(bar)
        val foot = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(9), 0, 0)
        }
        foot.addView(View(this).apply { background = roundBg(C.mint, 999) }, lp(dp(6), dp(6)))
        val nextTxt = if (next != null) {
            (if (Store.statusOf(next) == "pending") "待服 " else "下次 ") +
                    "${next.time.format(Store.TF)} · ${next.med.name}"
        } else if (st.total > 0) "今天的用药计划已全部处理" else "还没有添加药品"
        foot.addView(tv(nextTxt, 11f, C.text2).apply { maxLines = 1 }, lp(0, WRAP, 1f, 0, 6, 0, 0))
        info.addView(foot)

        // 唯一主行动号召：今日未确认的剂次一键打卡。
        // 放在进度卡内、页面最显眼处，彻底解决"想记录却找不到点哪里"。
        val openDoses = doses.filter { Store.logFor(it.key) == null }
        val cta = if (openDoses.isEmpty()) {
            blockBtn("✓ 今日已全部记录", C.mint, Color.TRANSPARENT, C.mint, size = 13f).apply { isClickable = false }
        } else {
            val label = if (openDoses.size == 1)
                "✓ 我已吃了 · ${openDoses[0].med.name}"
            else
                "✓ 我已吃了 · ${openDoses.size} 剂待确认"
            blockBtn(label, C.onMint, C.mint, size = 13f).apply {
                setOnClickListener { confirmOpenDoses(openDoses) }
            }
        }
        cta.setPadding(dp(12), dp(11), dp(12), dp(11))
        info.addView(cta, lp(MATCH, WRAP, 0f, 0, 12, 0, 0))

        hr.addView(info, lp(0, WRAP, 1f, 15, 0, 0, 0))
        hero.addView(hr)
        content.addView(hero, lp(MATCH, WRAP, 0f, 0, 0, 0, 0))

        /* 上次服药 */
        val last = Store.lastTakenToday(now)
        val lastCard = card(14).apply { setPadding(dp(14), dp(11), dp(14), dp(11)) }
        val lr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        lr.addView(tv("上次服药", 11.5f, C.muted))
        if (last != null) {
            val med = Store.getMed(last.medId)
            val t = Instant.ofEpochMilli(last.takenAt).atZone(ZoneId.systemDefault()).toLocalTime().format(Store.TF)
            lr.addView(tv(t, 15f, C.text, true), lp(WRAP, WRAP, 0f, 8, 0, 0, 0))
            lr.addView(tv(med?.name ?: "已删除药品", 12f, C.text2).apply { maxLines = 1 }, lp(WRAP, WRAP, 1f, 8, 0, 0, 0))
        } else {
            lr.addView(tv("今天还没有记录", 12.5f, C.muted), lp(0, WRAP, 1f, 8, 0, 0, 0))
        }
        lr.addView(actionBtn("补记", C.text2, Color.TRANSPARENT, C.lineStrong).apply {
            setPadding(dp(11), dp(5), dp(11), dp(5))
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
            setOnClickListener { quickLogDialog(null) }
        })
        lastCard.addView(lr)
        content.addView(lastCard, lp(MATCH, WRAP, 0f, 0, 10, 0, 0))

        /* 开药周期卡：距上次开药天数 / 是否到期 */
        content.addView(rxStatusCard(compact = true), lp(MATCH, WRAP, 0f, 0, 10, 0, 0))

        /* 待确认高亮卡 */
        if (pending.isNotEmpty()) {
            secTitle("待你确认", "${pending.size} 剂已超时")
            pending.forEach { content.addView(pendingCard(it)) }
        }

        if (st.missed > 0) {
            val n = card(14, C.amberDim, shade(C.amber, 80)).apply {
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }
            n.addView(tv("${st.missed} 次未记录", 13f, C.amber, true))
            n.addView(tv("可能已漏服，可在下方计划里补记", 12f, C.text2), lp(WRAP, WRAP, 0f, 0, 3, 0, 0))
            content.addView(n, lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        }

        val shop = Store.purchaseList()
        if (shop.isNotEmpty()) {
            val (m, info) = shop.first()
            val reason = when {
                info.expired -> "已过期 ${-info.expDays!!} 天"
                info.expiring && !info.low -> "${info.expDays} 天后过期"
                info.out -> "已经吃完了"
                else -> "只剩 ${Store.fmtStock(m.stock)}${m.doseUnit}，约 ${daysText(info)}的量"
            }
            val n = card(14, C.blueDim, shade(C.blue, 70)).apply {
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(tv("该买药了", 13f, C.blue, true))
            col.addView(tv("${m.name} · $reason", 12f, C.text2).apply { maxLines = 2 }, lp(WRAP, WRAP, 0f, 0, 3, 0, 0))
            r.addView(col, lp(0, WRAP, 1f))
            r.addView(actionBtn(if (shop.size > 1) "去补货 ${shop.size}" else "去补货", C.blue, C.blueDim).apply {
                setPadding(dp(12), dp(7), dp(12), dp(7))
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
                setOnClickListener { tab = "shop"; render(); scroller.scrollTo(0, 0) }
            }, lp(WRAP, WRAP, 0f, 10, 0, 0, 0))
            n.addView(r)
            content.addView(n, lp(MATCH, WRAP, 0f, 0, 0, 0, 0))
        }

        secTitle("今日计划", "${doses.size} 剂")
        if (doses.isEmpty()) {
            content.addView(emptyBox("今天没有用药安排", "去「药品」里添加药品和提醒时间"))
        } else {
            val tl = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            doses.forEach { tl.addView(doseRow(it, now)) }
            content.addView(tl)
        }

        val prn = Store.activeMeds().filter { it.schedType == "prn" }
        if (prn.isNotEmpty()) {
            secTitle("按需用药", "点了就记账扣库存")
            val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            prn.forEach { m ->
                val chipBox = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    background = roundBg(C.surface, 12, C.line)
                    isClickable = true
                    setOnClickListener {
                        Store.manualLog(m.id, System.currentTimeMillis(), m.doseAmount, "按需服用")
                        toast("已记录 ${m.name}")
                        afterChange()
                    }
                }
                chipBox.addView(View(this).apply { background = roundBg(m.color, 3) }, lp(dp(8), dp(8)))
                chipBox.addView(tv(m.name, 13f, C.text2), lp(WRAP, WRAP, 0f, 8, 0, 0, 0))
                row.addView(chipBox, lp(WRAP, WRAP, 0f, 0, 0, 8, 0))
            }
            hs.addView(row)
            content.addView(hs)
        }

        val tip = card(14).apply { setPadding(dp(14), dp(13), dp(14), dp(13)) }
        tip.addView(tv("为什么关掉通知还会响？", 13f, C.text, true))
        tip.addView(
            tv(
                "未确认的剂次不会消失：每 ${Store.nagMin} 分钟再提醒一次，超时越久越频繁。在上方进度卡或下方计划里点「✓ 已吃了」即可记录。",
                12.5f, C.muted
            ), lp(MATCH, WRAP, 0f, 0, 6, 0, 0)
        )
        content.addView(tip, lp(MATCH, WRAP, 0f, 0, 18, 0, 0))
    }

    /** 富文本：把后半段染成强调色（用于「已完成 3/4」） */
    private fun buildSpannable(prefix: String, accent: String, accentColor: Int): android.text.SpannableString {
        val s = android.text.SpannableString(prefix + accent)
        s.setSpan(android.text.style.ForegroundColorSpan(accentColor), prefix.length, s.length, 0)
        return s
    }

    private fun pendingCard(dose: Dose): View {
        val late = Duration.between(dose.at(), LocalDateTime.now()).toMinutes()
        val tint = if (late > 30) C.red else C.amber
        val bgDim = if (late > 30) C.redDim else C.amberDim
        val c = card(17, bgDim, shade(tint, 90)).apply {
            setPadding(dp(15), dp(14), dp(15), dp(14))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(tv(dose.time.format(Store.TF), 19f, C.text, true))
        left.addView(tv("超时 ${overdueText(dose.at())}", 10.5f, tint), lp(WRAP, WRAP, 0f, 0, 3, 0, 0))
        top.addView(left)

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val nameRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        nameRow.addView(View(this).apply { background = roundBg(dose.med.color, 999) }, lp(dp(7), dp(7)))
        nameRow.addView(tv(dose.med.name, 15f, C.text, true), lp(WRAP, WRAP, 0f, 7, 0, 0, 0))
        body.addView(nameRow)
        body.addView(
            tv(
                "${Store.fmtStock(dose.med.doseAmount)}${dose.med.doseUnit} · ${dose.med.food}" +
                        if (dose.med.purpose.isNotEmpty()) " · ${dose.med.purpose}" else "",
                12f, C.text2
            ), lp(WRAP, WRAP, 0f, 0, 4, 0, 0)
        )

        val acts = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        acts.addView(blockBtn("已吃了", C.onMint, C.mint, size = 13f).apply {
            setOnClickListener { takeDose(dose.key) }
        }, lp(0, WRAP, 1f))
        acts.addView(actionBtn("推迟", C.text2, Color.TRANSPARENT, C.lineStrong).apply {
            setOnClickListener { snoozeDialog(dose.key) }
        }, lp(WRAP, WRAP, 0f, 8, 0, 0, 0))
        acts.addView(actionBtn("跳过", shade(C.red, 220), Color.TRANSPARENT, shade(C.red, 70)).apply {
            setOnClickListener { skipDialog(dose.key) }
        }, lp(WRAP, WRAP, 0f, 8, 0, 0, 0))
        body.addView(acts)

        top.addView(body, lp(0, WRAP, 1f, 14, 0, 0, 0))
        c.addView(top)
        c.layoutParams = lp(MATCH, WRAP, 0f, 0, 0, 0, 10)
        return c
    }

    private fun doseRow(dose: Dose, now: LocalDateTime): View {
        val status = Store.effectiveStatus(dose, now)
        val log = Store.logFor(dose.key)
        val done = status == "taken"
        val wait = status == "pending" || status == "snoozed"
        val bad = status == "missed" || status == "skipped"

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(8))
        }

        // 左：时间 + 状态小字
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
        left.addView(tv(dose.time.format(Store.TF), 12.5f, C.text2, true).apply { width = dp(46) })
        val stateLabel = when (status) {
            "taken" -> "已服"
            "pending" -> "待确认"
            "snoozed" -> "推迟"
            "missed" -> "漏服"
            "skipped" -> "已跳过"
            else -> "待服"
        }
        val stateColor = if (done) C.mint else if (bad) C.red else if (wait) C.amber else C.muted
        left.addView(tv(stateLabel, 9.5f, stateColor), lp(dp(46), WRAP, 0f, 0, 3, 0, 0))
        row.addView(left)

        // 中：时间轴圆点（此处用固定高度占位，竖线在下一行由外层容器统一绘制效果简化为圆点）
        val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val dot = View(this).apply {
            background = when {
                done -> roundBg(C.mint, 999)
                bad -> roundBg(C.red, 999)
                wait -> GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.TRANSPARENT); setStroke(dp(2), C.amber) }
                else -> GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(C.surface2); setStroke(dp(2), C.lineStrong) }
            }
        }
        mid.addView(dot, lp(dp(11), dp(11), 0f, 0, 2, 0, 0))
        row.addView(mid, lp(dp(16), WRAP, 0f, 0, 13, 0, 0))

        // 右：药名 + 状态 chip + 详情 + 操作
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(tv(dose.med.name, 13f, if (done) C.text2 else C.text, !done), lp(0, WRAP, 1f))
        top.addView(chip(status, chipLabel(status, log, dose)))
        body.addView(top)
        body.addView(
            tv(
                "${Store.fmtStock(dose.med.doseAmount)}${dose.med.doseUnit} · ${dose.med.food}",
                11f, C.muted
            ), lp(WRAP, WRAP, 0f, 0, 3, 0, 0)
        )
        // 操作区：任何状态都要有明确入口。待办/推迟/待服 → 主操作「已吃了」；
        // 漏服/跳过 → 「补记」；已记录 → 「撤销」。绝不让用户找不到该点哪里。
        val acts = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(9), 0, 0)
        }
        when (status) {
            "taken" -> {
                if (log != null) {
                    acts.addView(actionBtn("撤销", C.red, Color.TRANSPARENT, shade(C.red, 60)).apply {
                        setPadding(dp(11), dp(5), dp(11), dp(5))
                        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f)
                        setOnClickListener {
                            Store.undoLog(log.id); toast("已撤销"); afterChange()
                        }
                    }, lp(WRAP, WRAP, 0f, 0, 8, 0, 0))
                }
            }
            "missed", "skipped" -> {
                acts.addView(actionBtn("补记", C.text2, Color.TRANSPARENT, C.lineStrong).apply {
                    setPadding(dp(11), dp(5), dp(11), dp(5))
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setOnClickListener { quickLogDialog(dose.med.id) }
                }, lp(WRAP, WRAP, 0f, 0, 8, 0, 0))
                if (log != null) {
                    acts.addView(actionBtn("撤销", C.red, Color.TRANSPARENT, shade(C.red, 60)).apply {
                        setPadding(dp(11), dp(5), dp(11), dp(5))
                        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f)
                        setOnClickListener {
                            Store.undoLog(log.id); toast("已撤销"); afterChange()
                        }
                    }, lp(WRAP, WRAP, 0f, 8, 8, 0, 0))
                }
            }
            else -> { // pending / snoozed / upcoming：待办，主操作永远是「已吃了」
                acts.addView(blockBtn("✓ 已吃了", C.onMint, C.mint, size = 12f).apply {
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    setOnClickListener { takeDose(dose.key) }
                }, lp(WRAP, WRAP, 0f, 0, 8, 0, 0))
                if (status == "pending" || status == "snoozed") {
                    acts.addView(actionBtn("推迟", C.text2, Color.TRANSPARENT, C.lineStrong).apply {
                        setPadding(dp(11), dp(6), dp(11), dp(6))
                        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f)
                        setOnClickListener { snoozeDialog(dose.key) }
                    }, lp(WRAP, WRAP, 0f, 8, 0, 0, 0))
                    acts.addView(actionBtn("跳过", shade(C.red, 220), Color.TRANSPARENT, shade(C.red, 70)).apply {
                        setPadding(dp(11), dp(6), dp(11), dp(6))
                        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f)
                        setOnClickListener { skipDialog(dose.key) }
                    }, lp(WRAP, WRAP, 0f, 8, 0, 0, 0))
                }
            }
        }
        body.addView(acts)
        row.addView(body, lp(0, WRAP, 1f))
        return row
    }

    /* ======================= 药品 ======================= */

    private fun buildMeds() {
        val meds = Store.activeMeds()
        val infos = meds.map { it to Store.medInfo(it) }
        val lowN = infos.count { it.second.low || it.second.out }
        val expN = infos.count { it.second.expiring || it.second.expired }

        header("用药清单", "我的药箱", "${meds.size} 种药品正在服用", "添加") {
            startActivity(Intent(this, MedEditActivity::class.java))
        }

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(stat("${meds.size}", "在服药品", C.text), lp(0, WRAP, 1f))
        row.addView(stat("$lowN", "需补货", if (lowN > 0) C.amber else C.text), lp(0, WRAP, 1f, 10, 0, 0, 0))
        row.addView(stat("$expN", "近效期", if (expN > 0) C.red else C.text), lp(0, WRAP, 1f, 10, 0, 0, 0))
        content.addView(row, lp(MATCH, WRAP, 0f, 0, 0, 0, 12))

        if (meds.isEmpty()) {
            content.addView(emptyBox("药箱是空的", "先添加一种药，再设置提醒时间"))
        } else {
            infos.forEach { (m, info) -> content.addView(medCard(m, info)) }
        }

        val archived = Store.meds.filter { it.archived }
        if (archived.isNotEmpty()) {
            sectionTitle("已停用")
            archived.forEach { m ->
                val r = card(12).apply { setPadding(dp(14), dp(12), dp(14), dp(12)) }
                val rr = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                rr.addView(tv(m.name, 13f, C.text2), lp(0, WRAP, 1f))
                rr.addView(actionBtn("恢复", C.mint, shade(C.mint, 30)).apply {
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
                    setOnClickListener { Store.archive(m.id, false); afterChange() }
                })
                r.addView(rr)
                content.addView(r, lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
            }
        }
    }

    private fun medCard(m: Med, info: MedInfo): View {
        val c = card(16).apply {
            setPadding(dp(15), dp(14), dp(15), dp(13))
            isClickable = true
            setOnClickListener { medDetailDialog(m) }
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(View(this).apply { background = roundBg(m.color, 3) }, lp(dp(10), dp(10)))
        val nameBox = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        nameBox.addView(tv(m.name, 15f, C.text, true))
        if (m.strength.isNotEmpty()) nameBox.addView(tv("  ${m.strength}", 11.5f, C.muted))
        top.addView(nameBox, lp(0, WRAP, 1f, 9, 0, 0, 0))

        when {
            info.out -> top.addView(pill("已吃完", C.red, shade(C.red, 34)))
            info.expired -> top.addView(pill("已过期", C.red, shade(C.red, 34)))
            info.low -> top.addView(pill("需补货", C.amber, shade(C.amber, 34)))
            info.expiring -> top.addView(pill("${info.expDays}天到期", C.amber, shade(C.amber, 34)))
        }
        c.addView(top)
        c.addView(
            tv("${scheduleText(m)} · 每次 ${Store.fmtStock(m.doseAmount)}${m.doseUnit} · ${m.food}", 12.5f, C.text2),
            lp(WRAP, WRAP, 0f, 0, 7, 0, 0)
        )

        val ratio = if (info.daysLeft.isFinite()) (info.daysLeft / 14.0).coerceIn(0.0, 1.0) else 1.0
        val frame = FrameLayout(this)
        frame.addView(View(this).apply { background = roundBg(C.surface2, 999) }, FrameLayout.LayoutParams(MATCH, dp(4)))
        val fill = View(this).apply { background = roundBg(m.color, 999) }
        frame.addView(fill, FrameLayout.LayoutParams(0, dp(4)))
        frame.post {
            val w = frame.width
            fill.layoutParams = FrameLayout.LayoutParams(
                (w * ratio).toInt().coerceAtLeast(if (ratio > 0) dp(4) else 0), dp(4)
            )
            fill.requestLayout()
        }
        val barRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        barRow.addView(frame, lp(0, dp(4), 1f))
        barRow.addView(
            tv("剩 ${Store.fmtStock(m.stock)}${m.doseUnit} · ${daysText(info)}", 11f, C.muted),
            lp(WRAP, WRAP, 0f, 10, 0, 0, 0)
        )
        c.addView(barRow, lp(MATCH, WRAP, 0f, 0, 10, 0, 0))
        c.layoutParams = lp(MATCH, WRAP, 0f, 0, 0, 0, 10)
        return c
    }

    /* ======================= 记录 ======================= */

    private fun buildLogs() {
        val now = LocalDateTime.now()
        val s7 = Store.stats7(now)
        header("坚持看得见", "服药记录", "每一次按时服药，都值得记录", "补记") { quickLogDialog(null) }

        /* 依从率大卡 */
        val rate = card(17).apply { setPadding(dp(16), dp(15), dp(16), dp(15)) }
        val rr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val rateNum = tv("${s7.rate}%", 30f, C.mint, true).apply { isSingleLine = true }
        rr.addView(rateNum)
        val rInfo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        rInfo.addView(tv("近 7 天依从率", 12f, C.text2), lp(WRAP, WRAP, 0f, 0, 16, 0, 0))
        rInfo.addView(buildSpannable("连续达标 ", "${s7.streak} 天", C.text).let {
            tv(it, 12f, C.text2)
        }, lp(WRAP, WRAP, 0f, 0, 4, 0, 0))
        rInfo.addView(tv(if (s7.missed == 0) "保持得很好，继续加油" else "有 ${s7.missed} 次漏服，记得补记", 11f, C.muted), lp(WRAP, WRAP, 0f, 0, 5, 0, 0))
        rr.addView(rInfo, lp(0, WRAP, 1f))
        rate.addView(rr)
        content.addView(rate, lp(MATCH, WRAP, 0f, 0, 0, 0, 12))

        /* 日历卡：右上角月历/周历切换 */
        val calCard = card(17).apply { setPadding(dp(12), dp(12), dp(12), dp(8)) }
        val calHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = roundBg(C.surface2, 8)
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
        val mBtn = actionBtn("月历", if (calMode == "month") C.mintInk else C.muted,
            if (calMode == "month") C.mint else Color.TRANSPARENT, size = 10.5f).apply {
            setPadding(dp(11), dp(4), dp(11), dp(4))
            setOnClickListener { calMode = "month"; render() }
        }
        val wBtn = actionBtn("周历", if (calMode == "week") C.mintInk else C.muted,
            if (calMode == "week") C.mint else Color.TRANSPARENT, size = 10.5f).apply {
            setPadding(dp(11), dp(4), dp(11), dp(4))
            setOnClickListener { calMode = "week"; render() }
        }
        tabs.addView(mBtn); tabs.addView(wBtn)
        calHead.addView(tabs, lp(WRAP, WRAP, 0f, 0, 0, 0, 0))
        calCard.addView(calHead)
        if (calMode == "month") {
            calCard.addView(calendarInner(), lp(MATCH, WRAP, 0f, 0, 0, 0, 0))
        } else {
            calCard.addView(weekInner(now), lp(MATCH, WRAP, 0f, 0, 6, 0, 0))
        }
        content.addView(calCard, lp(MATCH, WRAP, 0f, 0, 0, 0, 14))

        val st = Store.dayStats(selDay, now)
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(2), dp(8))
        }
        head.addView(
            tv("${selDay.monthValue}月${selDay.dayOfMonth}日 周${Store.WEEK[selDay.dayOfWeek.value % 7]}", 14f, C.text, true),
            lp(0, WRAP, 1f)
        )
        head.addView(tv(if (st != null) "${st.taken}/${st.total} 已服" else "无用药计划", 11.5f, C.muted))
        content.addView(head)

        if (st == null) {
            content.addView(emptyBox("这天没有用药安排", ""))
            return
        }

        if (st == null) {
            content.addView(emptyBox("这天没有用药安排", ""))
            return
        }

        Store.dosesFor(selDay).forEach { d ->
            val status = Store.statusOf(d, now)
            val log = Store.logFor(d.key)
            val r = card(12).apply { setPadding(dp(13), dp(11), dp(13), dp(11)) }
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            line.addView(tv(d.time.format(Store.TF), 12f, C.muted).apply { width = dp(40) })
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(tv(d.med.name, 13.5f, C.text))
            val sub = StringBuilder("${Store.fmtStock(d.med.doseAmount)}${d.med.doseUnit} · ${d.med.food}")
            if (log != null && log.status == "taken" && log.takenAt > 0) {
                val t = Instant.ofEpochMilli(log.takenAt).atZone(ZoneId.systemDefault()).toLocalTime().format(Store.TF)
                sub.append(" · $t 打卡")
            }
            if (log != null && log.note.isNotEmpty()) sub.append(" · ${log.note}")
            col.addView(tv(sub.toString(), 11.5f, C.muted), lp(WRAP, WRAP, 0f, 0, 2, 0, 0))
            line.addView(col, lp(0, WRAP, 1f, 6, 0, 0, 0))
            line.addView(chip(status, chipLabel(status, log, d)))
            r.addView(line)

            if (log != null || status == "missed") {
                val acts = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(8), 0, 0)
                }
                if (status == "missed") {
                    acts.addView(actionBtn("补记", C.text2, Color.TRANSPARENT, C.lineStrong).apply {
                        setPadding(dp(11), dp(5), dp(11), dp(5))
                        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f)
                        setOnClickListener { quickLogDialog(d.med.id) }
                    })
                }
                if (log != null) {
                    acts.addView(actionBtn("撤销", C.red, Color.TRANSPARENT, shade(C.red, 60)).apply {
                        setPadding(dp(11), dp(5), dp(11), dp(5))
                        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f)
                        setOnClickListener {
                            Store.undoLog(log.id); toast("已撤销"); afterChange()
                        }
                    }, lp(WRAP, WRAP, 0f, 8, 0, 0, 0))
                }
                r.addView(acts)
            }
            content.addView(r, lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
        }

        val manual = Store.logs.filter {
            it.source == "manual" &&
                    Instant.ofEpochMilli(it.takenAt).atZone(ZoneId.systemDefault()).toLocalDate() == selDay
        }
        if (manual.isNotEmpty()) {
            sectionTitle("补记 / 按需")
            manual.forEach { l ->
                val m = Store.getMed(l.medId)
                val r = card(12).apply { setPadding(dp(13), dp(11), dp(13), dp(11)) }
                val line = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val t = Instant.ofEpochMilli(l.takenAt).atZone(ZoneId.systemDefault()).toLocalTime().format(Store.TF)
                line.addView(tv(t, 12f, C.muted).apply { width = dp(40) })
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                col.addView(tv(m?.name ?: "已删除药品", 13.5f, C.text))
                col.addView(
                    tv(
                        "${Store.fmtStock(l.amount)}${m?.doseUnit ?: ""} · 手动记录" +
                                if (l.note.isNotEmpty()) " · ${l.note}" else "", 11.5f, C.muted
                    ), lp(WRAP, WRAP, 0f, 0, 2, 0, 0)
                )
                line.addView(col, lp(0, WRAP, 1f, 6, 0, 0, 0))
                line.addView(chip("taken", "已服"))
                r.addView(line)
                r.addView(actionBtn("撤销", C.red, Color.TRANSPARENT, shade(C.red, 60)).apply {
                    setPadding(dp(11), dp(5), dp(11), dp(5))
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setOnClickListener { Store.undoLog(l.id); toast("已撤销"); afterChange() }
                }, lp(WRAP, WRAP, 0f, 0, 8, 0, 0))
                content.addView(r, lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
            }
        }
    }

    /** 月历主体（翻月头 + 星期行 + 日期网格），外层卡片由调用方提供 */
    private fun calendarInner(): View {
        val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(actionBtn("‹", C.text2, C.surface2).apply {
            setPadding(dp(12), dp(2), dp(12), dp(2))
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18f)
            setOnClickListener { month = month.minusMonths(1); render() }
        })
        head.addView(
            tv("${month.year} 年 ${month.monthValue} 月", 13.5f, C.text, true).apply { gravity = Gravity.CENTER },
            lp(0, WRAP, 1f)
        )
        head.addView(actionBtn("›", C.text2, C.surface2).apply {
            setPadding(dp(12), dp(2), dp(12), dp(2))
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18f)
            setOnClickListener { month = month.plusMonths(1); render() }
        })
        c.addView(head)

        val weekRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(4))
        }
        listOf("一", "二", "三", "四", "五", "六", "日").forEach {
            weekRow.addView(tv(it, 10.5f, C.muted).apply { gravity = Gravity.CENTER }, lp(0, WRAP, 1f))
        }
        c.addView(weekRow)

        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val offset = (month.atDay(1).dayOfWeek.value + 6) % 7
        val days = month.lengthOfMonth()
        val now = LocalDateTime.now()
        val rowH = 40
        var day = 1
        for (r in 0 until 6) {
            if (day > days) break
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                isBaselineAligned = false
            }
            for (col in 0 until 7) {
                if ((r == 0 && col < offset) || day > days) {
                    row.addView(View(this), lp(0, dp(rowH), 1f))
                    continue
                }
                val date = month.atDay(day)
                val st = Store.dayStats(date, now)
                val isSel = date == selDay
                val isToday = date == LocalDate.now()
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    isClickable = true
                    setOnClickListener { selDay = date; render() }
                }
                // 选中态画在数字本身上（固定 30dp 方块），保证底框与数字永远同心
                cell.addView(
                    tv(
                        "$day", 13f,
                        when {
                            isToday -> C.mint
                            isSel -> C.text
                            else -> C.text2
                        },
                        isToday || isSel
                    ).apply {
                        gravity = Gravity.CENTER
                        layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
                        if (isSel) background = roundBg(C.surface2, 10, C.lineStrong)
                    }
                )
                val dotColor = when {
                    st == null -> Color.TRANSPARENT
                    st.missed > 0 || st.skipped > 0 -> C.red
                    st.taken == st.total && st.total > 0 -> C.mint
                    else -> C.amber
                }
                cell.addView(
                    View(this).apply { background = roundBg(dotColor, 999) },
                    lp(dp(4), dp(4), 0f, 0, 2, 0, 0)
                )
                row.addView(cell, lp(0, dp(rowH), 1f))
                day++
            }
            grid.addView(row)
        }
        c.addView(grid)
        return c
    }

    /** 周历主体：以 selDay 所在周为准，周一到周日七天，带状态点 */
    private fun weekInner(now: LocalDateTime): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val monday = selDay.minusDays((selDay.dayOfWeek.value - 1).toLong())
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 0 until 7) {
            val date = monday.plusDays(i.toLong())
            val isSel = date == selDay
            val isToday = date == LocalDate.now()
            val st = Store.dayStats(date, now)
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                setOnClickListener { selDay = date; render() }
                setPadding(dp(2), dp(9), dp(2), dp(8))
                background = roundBg(if (isSel) C.mint else Color.TRANSPARENT, 13)
            }
            val w = tv(Store.WEEK[date.dayOfWeek.value % 7], 10f,
                if (isSel) C.mintInk else C.muted)
            cell.addView(w)
            cell.addView(tv("${date.dayOfMonth}", 15f,
                if (isSel) C.mintInk else if (isToday) C.mint else C.text, true),
                lp(WRAP, WRAP, 0f, 0, 5, 0, 0))
            val dotColor = when {
                st == null -> Color.TRANSPARENT
                st.missed > 0 || st.skipped > 0 -> if (isSel) C.mintInk else C.red
                st.taken == st.total && st.total > 0 -> if (isSel) C.mintInk else C.mint
                else -> if (isSel) C.mintInk else C.amber
            }
            cell.addView(View(this).apply { background = roundBg(dotColor, 999) },
                lp(dp(4), dp(4), 0f, 0, 5, 0, 0))
            row.addView(cell, lp(0, WRAP, 1f))
        }
        wrap.addView(row)
        // 翻周按钮
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        nav.addView(actionBtn("‹ 上一周", C.text2, C.surface2, size = 11f).apply {
            setPadding(dp(12), dp(5), dp(12), dp(5))
            setOnClickListener { selDay = selDay.minusWeeks(1); render() }
        }, lp(0, WRAP, 1f))
        nav.addView(actionBtn("下一周 ›", C.text2, C.surface2, size = 11f).apply {
            setPadding(dp(12), dp(5), dp(12), dp(5))
            setOnClickListener { selDay = selDay.plusWeeks(1); render() }
        }, lp(0, WRAP, 1f, 0, 8, 0, 0))
        wrap.addView(nav)
        return wrap
    }

    /* ======================= 购药 ======================= */

    private fun buildShop() {
        val list = Store.purchaseList()
        header("库存与效期预警", "购药提醒", "及时补货，别断药")

        /* 开药周期 + 历史（独立于库存预警，始终显示） */
        content.addView(rxStatusCard(compact = false), lp(MATCH, WRAP, 0f, 0, 0, 0, 6))
        rxHistory()

        sectionTitle("库存与效期", "按用法估算可服用天数")
        if (list.isEmpty()) {
            content.addView(emptyBox("暂时不用买药", "库存充足、效期正常。用完或快过期时会出现在这里。"))
            return
        }
        content.addView(
            tv("按当前用法估算可服用天数，剩余 ≤5 天或效期 ≤30 天即提醒。", 11.5f, C.muted),
            lp(MATCH, WRAP, 0f, 2, 0, 2, 12)
        )

        list.forEach { (m, info) ->
            val c = card(16).apply { setPadding(dp(15), dp(14), dp(15), dp(13)) }
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(View(this).apply { background = roundBg(m.color, 3) }, lp(dp(9), dp(9)))
            val nameBox = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            nameBox.addView(tv(m.name, 15f, C.text, true))
            if (m.strength.isNotEmpty()) nameBox.addView(tv("  ${m.strength}", 11.5f, C.muted))
            top.addView(nameBox, lp(0, WRAP, 1f, 9, 0, 0, 0))
            top.addView(
                when {
                    info.out -> pill("已吃完", C.red, shade(C.red, 34))
                    info.expired -> pill("已过期", C.red, shade(C.red, 34))
                    info.expiring -> pill("近效期", C.amber, shade(C.amber, 34))
                    else -> pill("库存不足", C.amber, shade(C.amber, 34))
                }
            )
            c.addView(top)

            val reason = when {
                info.expired -> "已过期 ${-info.expDays!!} 天"
                info.out -> "已经吃完了"
                info.expiring && info.low -> "只剩 ${Store.fmtStock(m.stock)}${m.doseUnit}；${info.expDays} 天后过期"
                info.expiring -> "${info.expDays} 天后过期"
                else -> "只剩 ${Store.fmtStock(m.stock)}${m.doseUnit}，约 ${daysText(info)}的量"
            }
            c.addView(tv(reason, 12.5f, C.text2), lp(WRAP, WRAP, 0f, 0, 8, 0, 0))

            val foot = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, 0)
            }
            foot.addView(tv("建议补 ${Store.suggestQty(m)}${m.doseUnit}", 12f, C.muted), lp(0, WRAP, 1f))
            foot.addView(actionBtn("已购买", C.onMint, C.mint).apply {
                setPadding(dp(16), dp(8), dp(16), dp(8))
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setOnClickListener { buyDialog(m) }
            })
            c.addView(foot)
            content.addView(c, lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        }

        content.addView(blockBtn("复制购物清单", C.text2, C.surface, C.line).apply {
            setOnClickListener { copyShopList() }
        }, lp(MATCH, WRAP, 0f, 0, 6, 0, 0))
    }

    private fun copyShopList() {
        val sb = StringBuilder("【购药清单】${LocalDate.now()}\n")
        Store.purchaseList().forEach { (m, _) ->
            sb.append("· ${m.name} × ${Store.suggestQty(m)}${m.doseUnit}\n")
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("购药清单", sb.toString()))
        toast("购物清单已复制")
    }

    /* ======================= 开药记录 ======================= */

    /**
     * 开药周期状态卡。compact=true 用于今天页（紧凑，只显示状态+记录按钮）；
     * compact=false 用于购药页（额外显示历史提示）。
     */
    private fun rxStatusCard(compact: Boolean = false): View {
        val days = Store.daysSinceLastVisit()
        val due = Store.rxDue()
        val last = Store.lastVisit()
        val cardBg = when {
            last == null -> C.surface
            due -> C.amberDim
            else -> C.surface
        }
        val stroke = if (due && last != null) shade(C.amber, 80) else C.line
        val c = card(16, cardBg, stroke).apply { setPadding(dp(15), dp(14), dp(15), dp(14)) }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(View(this).apply {
            background = roundBg(if (due && last != null) C.amber else C.mint, 999)
        }, lp(dp(9), dp(9)))
        top.addView(tv("开药周期", 13.5f, C.text, true), lp(0, WRAP, 1f, 9, 0, 0, 0))
        if (last != null && due) {
            top.addView(pill("可以去开药了", C.amber, shade(C.amber, 34)))
        }
        c.addView(top)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(0, dp(10), 0, 0)
        }
        if (days == null) {
            row.addView(tv("还没记录", 18f, C.text, true))
            row.addView(tv("上次去医院开药的时间", 11.5f, C.muted), lp(0, WRAP, 1f, 10, 0, 0, 0))
        } else {
            val numColor = if (due) C.amber else C.text
            row.addView(tv("$days", 34f, numColor, true))
            row.addView(tv("天没开药", 13f, C.text2), lp(WRAP, WRAP, 0f, 0, 0, 4, 0))
            val hint = if (due)
                "已达最短间隔 ${Store.rxIntervalDays} 天，可安排复诊开药"
            else
                "还需 ${Store.daysUntilDue()} 天（最短间隔 ${Store.rxIntervalDays} 天）"
            row.addView(tv(hint, 11.5f, if (due) C.amber else C.muted), lp(0, WRAP, 1f, 10, 0, 0, 0))
        }
        c.addView(row)

        val sub = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(9), 0, 0)
        }
        val lastTxt = if (last != null) {
            val where = if (last.hospital.isNotEmpty()) " · ${last.hospital}" else ""
            "上次 ${last.date}$where"
        } else "记录后可自动算间隔、到期提醒"
        sub.addView(tv(lastTxt, 11.5f, C.muted).apply { maxLines = 1 }, lp(0, WRAP, 1f, 0, 0, 8, 0))
        sub.addView(actionBtn("记录开药", if (due && last != null) C.onMint else C.mint,
            if (due && last != null) C.amber else C.mintDim).apply {
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
            setOnClickListener { rxVisitDialog(null) }
        })
        c.addView(sub)

        if (!compact) {
            val n = Store.visits.size
            if (n > 0) {
                c.addView(tv("共 $n 次开药记录，可在下方查看或编辑", 11f, C.muted), lp(WRAP, WRAP, 0f, 0, 10, 0, 0))
            }
        }
        return c
    }

    /** 新增 / 编辑一次开药记录 */
    private fun rxVisitDialog(existing: com.medreminder.app.RxVisit?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        var date = existing?.atDate() ?: LocalDate.now()
        val dateTv = tv("${date.monthValue}月${date.dayOfMonth}日", 14f, C.mint, true).apply {
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundBg(C.surface2, 8, C.line)
            isClickable = true
            setOnClickListener {
                DatePickerDialog(this@MainActivity, { _, y, mo, d ->
                    date = LocalDate.of(y, mo + 1, d)
                    text = "${date.monthValue}月${date.dayOfMonth}日"
                }, date.year, date.monthValue - 1, date.dayOfMonth).show()
            }
        }
        box.addView(tv("开药日期", 11.5f, C.muted))
        box.addView(dateTv, lp(MATCH, WRAP, 0f, 0, 6, 0, 10))
        box.addView(tv("医院 / 科室（可选）", 11.5f, C.muted))
        val hospital = EditText(this).apply {
            hint = "例如：市一院 内科"
            setText(existing?.hospital ?: "")
            setTextColor(C.text)
            setHintTextColor(C.muted)
            backgroundTintList = android.content.res.ColorStateList.valueOf(C.mint)
        }
        box.addView(hospital, lp(MATCH, WRAP, 0f, 0, 6, 0, 10))
        box.addView(tv("备注（可选）", 11.5f, C.muted))
        val note = EditText(this).apply {
            hint = "例如：开了 28 天的量"
            setText(existing?.note ?: "")
            setTextColor(C.text)
            setHintTextColor(C.muted)
            backgroundTintList = android.content.res.ColorStateList.valueOf(C.mint)
        }
        box.addView(note, lp(MATCH, WRAP, 0f, 0, 6, 0, 4))

        val b = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "记录开药" else "编辑开药记录")
            .setView(box)
            .setPositiveButton("保存", null)
            .setNegativeButton("取消", null)
        if (existing != null) b.setNeutralButton("删除", null)
        val dlg = b.create()
        dlg.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val v = existing ?: com.medreminder.app.RxVisit()
            v.date = date.toString()
            v.hospital = hospital.text.toString().trim()
            v.note = note.text.toString().trim()
            Store.upsertVisit(v)
            dlg.dismiss()
            toast("已记录开药")
            afterChange()
        }
        if (existing != null) {
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage("删除这次开药记录？")
                    .setPositiveButton("删除") { _, _ ->
                        Store.deleteVisit(existing.id); dlg.dismiss(); toast("已删除"); afterChange()
                    }
                    .setNegativeButton("取消", null).show()
            }
        }
    }

    /** 购药页：开药历史列表 */
    private fun rxHistory() {
        val visits = Store.sortedVisits()
        sectionTitle("开药历史", "${visits.size} 次")
        if (visits.isEmpty()) {
            content.addView(emptyBox("还没有开药记录", "点上方「记录开药」添加，之后会自动算间隔"))
            return
        }
        visits.forEach { v ->
            val c = card(13).apply {
                setPadding(dp(14), dp(11), dp(14), dp(11))
                isClickable = true
                setOnClickListener { rxVisitDialog(v) }
            }
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val d = v.atDate()
            r.addView(tv(d?.let { "${it.monthValue}月${it.dayOfMonth}日" } ?: v.date, 14f, C.text, true))
            val detail = buildString {
                if (v.hospital.isNotEmpty()) append(v.hospital)
                if (v.note.isNotEmpty()) { if (isNotEmpty()) append(" · "); append(v.note) }
            }
            if (detail.isNotEmpty()) {
                r.addView(tv(detail, 11.5f, C.text2).apply { maxLines = 1 }, lp(0, WRAP, 1f, 10, 0, 8, 0))
            }
            c.addView(r)
            content.addView(c, lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
        }
    }

    /* ======================= 设置 ======================= */

    private fun buildSettings() {
        header("偏好与设置", "我的", "提醒 · 隐私 · 数据", avatar = "D")

        /* 用户卡 */
        val profile = card(17).apply { setPadding(dp(15), dp(14), dp(15), dp(14)) }
        val pr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        pr.addView(tv("D", 19f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = roundBg(C.mint, 16)
            width = dp(52); height = dp(52)
        })
        val days = try {
            Store.logs.map { Instant.ofEpochMilli(it.takenAt).atZone(ZoneId.systemDefault()).toLocalDate() }
                .distinct().size
        } catch (e: Exception) { 0 }
        val pcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pcol.addView(tv("Domain", 16f, C.text, true), lp(WRAP, WRAP, 0f, 0, 14, 0, 0))
        pcol.addView(tv("已坚持记录 $days 天", 11.5f, C.muted))
        pr.addView(pcol, lp(0, WRAP, 1f))
        profile.addView(pr)
        content.addView(profile, lp(MATCH, WRAP, 0f, 0, 0, 0, 0))

        /* 外观主题 */
        var g = group("外观主题")
        row2(g, "界面主题", "星夜为深色，晨光为浅色，或跟随系统", null, first = true)
        val themeSeg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(12))
        }
        val themeOptions = listOf("system" to "跟随系统", "dark" to "星夜", "light" to "晨光")
        themeOptions.forEach { (key, label) ->
            val on = Store.theme == key
            themeSeg.addView(actionBtn(label, if (on) C.onMint else C.muted,
                if (on) C.mint else C.surface2, size = 11.5f).apply {
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    if (Store.theme != key) {
                        Store.theme = key; Store.save()
                        C.applyTheme(Store.isDark(this@MainActivity))
                        recreate()
                    }
                }
            }, lp(0, WRAP, 1f, 0, 0, 6, 0))
        }
        g.addView(themeSeg)

        g = group("提醒强度")
        row2(g, "重复提醒间隔", "未确认就一直按这个节奏提醒", null, first = true)
        val seg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(12))
        }
        listOf(3, 5, 10, 15).forEach { n ->
            val on = Store.nagMin == n
            seg.addView(actionBtn("$n 分", if (on) C.onMint else C.muted, if (on) C.mint else C.surface2, size = 11.5f).apply {
                setPadding(dp(10), dp(6), dp(10), dp(6))
                setOnClickListener { Store.nagMin = n; Store.save(); afterChange() }
            }, lp(WRAP, WRAP, 0f, 0, 0, 6, 0))
        }
        g.addView(seg)

        // 诊断：用户自己能确认系统是不是真的排上了下一次唤醒
        val wake = Alarms.nextWakeAtMs(this)
        val wakeTxt = if (wake == null) "暂无计划（没有待服或待提醒）" else {
            val mins = (wake - System.currentTimeMillis()) / 60_000L
            val hm = java.time.Instant.ofEpochMilli(wake)
                .atZone(ZoneId.systemDefault()).toLocalTime()
                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
            when {
                mins <= 0L -> "$hm · 即刻"
                mins < 60L -> "$hm · $mins 分钟后"
                else -> "$hm · ${mins / 60} 小时 ${mins % 60} 分后"
            }
        }
        row2(g, "下次唤醒", wakeTxt, null)

        switchRow(g, "超时加密", "超时 15 分钟缩短到 3 分钟，1 小时后再缩到 2 分钟", Store.escalate) {
            Store.escalate = it; Store.save(); afterChange()
        }
        switchRow(g, "声音", "系统闹钟类提示音", Store.sound) { Store.sound = it; Store.save(); afterChange() }
        switchRow(g, "震动", "手机与手环同步震动", Store.vibrate) { Store.vibrate = it; Store.save(); afterChange() }
        switchRow(g, "夜间免打扰", "开启后静音，提醒仍保留，间隔放慢 4 倍", Store.quiet) {
            Store.quiet = it; Store.save(); afterChange()
        }
        if (Store.quiet) {
            val r = row2(g, "免打扰时段", null, null)
            val times = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            times.addView(timeText(Store.quietStart) { Store.quietStart = it; Store.save(); afterChange() })
            times.addView(tv("—", 12f, C.muted).apply { setPadding(dp(6), 0, dp(6), 0) })
            times.addView(timeText(Store.quietEnd) { Store.quietEnd = it; Store.save(); afterChange() })
            r.addView(times)
        }
        row2(g, "补服窗口", "超过这个时间转为漏服（仍可补记）", null)
        val seg2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(12))
        }
        listOf(6, 12, 24).forEach { n ->
            val on = Store.catchupHours == n
            seg2.addView(actionBtn("$n 小时", if (on) C.onMint else C.muted, if (on) C.mint else C.surface2, size = 11.5f).apply {
                setPadding(dp(10), dp(6), dp(10), dp(6))
                setOnClickListener { Store.catchupHours = n; Store.save(); afterChange() }
            }, lp(WRAP, WRAP, 0f, 0, 0, 6, 0))
        }
        g.addView(seg2)

        /* 开药周期设置 */
        g = group("开药周期")
        row2(g, "最短开药间隔", "距上次开药达到这个天数就提示可以去开药", null, first = true)
        val rxSeg = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(12)) }
        listOf(14, 28, 30, 42, 90).forEach { n ->
            val on = Store.rxIntervalDays == n
            rxSeg.addView(actionBtn("$n 天", if (on) C.onMint else C.muted,
                if (on) C.mint else C.surface2, size = 11.5f).apply {
                setPadding(dp(10), dp(6), dp(10), dp(6))
                setOnClickListener { Store.setRxInterval(n); afterChange() }
            }, lp(0, WRAP, 1f, 0, 0, 6, 0))
        }
        g.addView(rxSeg)
        switchRow(g, "到期提醒", "达到间隔时发一次通知提醒去开药", Store.rxReminder) {
            Store.rxReminder = it; Store.save(); afterChange()
        }
        val rxRow = row2(g, "查看开药记录", "新增和编辑每次去医院开药的时间", null)
        rxRow.isClickable = true
        rxRow.setOnClickListener { tab = "shop"; render(); scroller.scrollTo(0, 0) }

        g = group("隐私")
        switchRow(
            g, "隐藏药品名",
            "通知栏、锁屏全屏提醒、手环镜像只显示「该吃药了」，不出现药名、剂量、用法和备注。App 内照常显示，下次提醒起生效。",
            Store.hideName, first = true
        ) { Store.hideName = it; Store.save(); afterChange() }

        g = group("权限与保活")
        val notifOk = Notifier.canNotify(this)
        permissionRow(g, "通知权限", if (notifOk) "已开启" else "未开启，提醒无法送达", notifOk, "去开启", first = true) {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 11)
            else openAppSettings()
        }
        val exactOk = Alarms.canExact(this)
        permissionRow(g, "精确闹钟", if (exactOk) "已开启" else "未开启，提醒可能延迟", exactOk, "去开启") {
            if (Build.VERSION.SDK_INT >= 31) {
                runCatching {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                }.onFailure { openAppSettings() }
            } else openAppSettings()
        }
        permissionRow(g, "全屏提醒", "锁屏时直接亮屏显示", true, "设置") {
            if (Build.VERSION.SDK_INT >= 34) {
                runCatching {
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
                }.onFailure { openAppSettings() }
            } else openAppSettings()
        }
        permissionRow(g, "后台保活", "小米手机需允许自启动，省电策略设为「无限制」", false, "去设置") { openAppSettings() }

        g = group("小米手环")
        val bandTip = tv(
            "手环跑的是 RTOS，不能安装第三方 App。可行做法是让手机通知镜像到手环：\n" +
                    "1. 小米运动健康 → 设备 → 通知与来电 → 应用通知 → 打开「记得吃药」\n" +
                    "2. 保持蓝牙连接，提醒时手环会震动并显示" +
                    (if (Store.hideName) "「该吃药了」（已开启隐私模式，不显示药名）" else "药名") +
                    "\n3. 仍然需要在手机上点「已吃了」，提醒才会停",
            12f, C.text2
        ).apply { setLineSpacing(dp(5).toFloat(), 1f) }
        g.addView(bandTip, lp(MATCH, WRAP, 0f, 0, dp(14), 0, dp(10)))
        g.addView(blockBtn("打开小米运动健康", C.text, C.surface2, C.line).apply {
            setOnClickListener { openMiFitness() }
        }, lp(MATCH, WRAP, 0f, 0, 0, 0, dp(12)))

        g = group("测试")
        row2(g, "立即触发一次提醒", if (Store.pendingDoses().isEmpty()) "模拟一条到点提醒" else "当前有 ${Store.pendingDoses().size} 个待确认", null, first = true)
        g.addView(blockBtn("试一下", C.onMint, C.mint).apply {
            setOnClickListener { testAlarm() }
        }, lp(MATCH, WRAP, 0f, 0, 0, 0, dp(12)))

        g = group("数据备份")
        row2(g, "导出备份文件", "含药品、记录与设置，可换机恢复", null, first = true)
        g.addView(blockBtn("导出到文件", C.onMint, C.mint).apply {
            setOnClickListener { exportToFile(false) }
        }, lp(MATCH, WRAP, 0f, 0, 0, 0, dp(8)))
        g.addView(blockBtn("从文件恢复", C.text, C.surface2, C.line).apply {
            setOnClickListener { importFromFile() }
        }, lp(MATCH, WRAP, 0f, 0, 0, 0, dp(8)))

        if (Store.hasBrokenBackup()) {
            g.addView(
                tv("上次启动时数据解析失败，原始内容已留存，可导出后人工抢救。", 11.5f, C.red)
                    .apply { setLineSpacing(dp(3).toFloat(), 1f) },
                lp(MATCH, WRAP, 0f, 0, 0, 0, dp(6))
            )
            g.addView(blockBtn("导出上次损坏的数据", C.amber, Color.TRANSPARENT, shade(C.amber, 60)).apply {
                setOnClickListener { exportToFile(true) }
            }, lp(MATCH, WRAP, 0f, 0, 0, 0, dp(10)))
        }

        g.addView(blockBtn("导出到剪贴板", C.text2, C.surface2, C.line).apply {
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("med-backup", Store.exportBackup()))
                toast("备份 JSON 已复制到剪贴板")
            }
        }, lp(MATCH, WRAP, 0f, 0, 0, 0, dp(8)))
        g.addView(blockBtn("恢复演示数据", C.text, C.surface2, C.line).apply {
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage("用演示数据覆盖当前内容？")
                    .setPositiveButton("确定") { _, _ -> Store.resetDemo(); afterChange() }
                    .setNegativeButton("取消", null).show()
            }
        }, lp(MATCH, WRAP, 0f, 0, 0, 0, dp(8)))
        g.addView(blockBtn("清空全部数据", C.red, Color.TRANSPARENT, shade(C.red, 60)).apply {
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage("删除所有药品与记录？该操作不可恢复。")
                    .setPositiveButton("清空") { _, _ -> Store.clearAll(); afterChange() }
                    .setNegativeButton("取消", null).show()
            }
        }, lp(MATCH, WRAP, 0f, 0, 0, 0, dp(12)))

        /* ---- 关于 / 作者声明 ---- */
        g = group("关于")
        row2(g, "记得吃药", "版本 ${appVersion()} · MIT License", null, first = true)
        row2(g, "作者", "© 2026 Domain", null)

        val updRow = row2(g, "检查更新", "从 GitHub Release 下载新版本", null)
        updRow.isClickable = true
        updRow.setOnClickListener { manualCheckUpdate() }

        switchRow(
            g, "自动检查更新",
            "启动时向 GitHub 查询一次，6 小时内不重复请求",
            Store.autoUpdate
        ) { Store.autoUpdate = it; Store.save(); afterChange() }

        val repoRow = row2(g, "源码仓库", REPO_URL.removePrefix("https://"), null)
        repoRow.isClickable = true
        repoRow.setOnClickListener { openUrl(REPO_URL) }

        val licRow = row2(g, "开源协议", "MIT · 点击查看全文", null)
        licRow.isClickable = true
        licRow.setOnClickListener { showLicense() }

        content.addView(
            tv("本应用仅用于服药提醒与记录，不提供任何医疗建议；具体用药方案请遵医嘱。", 11.5f, C.muted)
                .apply { setLineSpacing(dp(4).toFloat(), 1f); setPadding(dp(4), dp(2), dp(4), 0) },
            lp(MATCH, WRAP, 0f, 0, dp(14), 0, 0)
        )

        content.addView(
            tv("© 2026 Domain · MIT License\n数据保存在本机，提醒依赖系统闹钟\n请勿在电池优化中限制本应用", 11f, C.muted)
                .apply { gravity = Gravity.CENTER; setLineSpacing(dp(4).toFloat(), 1f) },
            lp(MATCH, WRAP, 0f, 0, dp(22), 0, 0)
        )
    }

    /* ======================= 通用控件 ======================= */

    /**
     * 设计稿头部：eyebrow（日期/栏目） + 25sp 粗标题 + 副标题 + 可选头像 + 可选操作按钮。
     * avatar 传 null 时不显示头像；sub 传 null 时不显示副标题。
     */
    private fun header(
        eyebrow: String, title: String, sub: String? = null,
        action: String? = null, avatar: String? = null, onAction: () -> Unit = {}
    ) {
        val h = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(16))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(tv(eyebrow, 11.5f, C.muted).apply { letterSpacing = 0.3f })
        col.addView(tv(title, 25f, C.text, true).apply {
            setPadding(0, dp(5), 0, 0); isSingleLine = true
        }, lp(WRAP, WRAP))
        if (sub != null) {
            col.addView(tv(sub, 12.5f, C.text2), lp(WRAP, WRAP, 0f, 0, 5, 0, 0))
        }
        h.addView(col, lp(0, WRAP, 1f))
        if (avatar != null) {
            h.addView(tv(avatar, 14f, C.mint, true).apply {
                gravity = Gravity.CENTER
                background = roundBg(C.mintDim, 13)
                setPadding(0, dp(9), 0, dp(9))
                width = dp(38); height = dp(38)
            }, lp(WRAP, WRAP, 0f, 12, 0, 0))
        } else if (action != null) {
            h.addView(actionBtn(action, C.onMint, C.mint).apply {
                setPadding(dp(15), dp(9), dp(15), dp(9))
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(Typeface.DEFAULT_BOLD)
                setOnClickListener { onAction() }
            }, lp(WRAP, WRAP, 0f, 12, 0, 0))
        }
        content.addView(h)
    }

    /** 设计稿分区标题：左粗标题 + 右弱提示 */
    private fun secTitle(text: String, trailing: String? = null, top: Int = 19) {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        r.addView(tv(text, 13.5f, C.text, true))
        if (trailing != null) {
            r.addView(tv(trailing, 11f, C.muted).apply { gravity = Gravity.END }, lp(0, WRAP, 1f))
        }
        content.addView(r, lp(MATCH, WRAP, 0f, top, 2, 0, 10))
    }

    /** 设计稿统计小卡：上大数字 + 下标签 */
    private fun stat(value: String, label: String, color: Int): View {
        val c = card(13).apply { setPadding(dp(12), dp(11), dp(12), dp(10)) }
        c.addView(tv(value, 20f, color, true))
        c.addView(tv(label, 11f, C.muted), lp(WRAP, WRAP, 0f, 0, 2, 0, 0))
        return c
    }

    private fun sectionTitle(text: String, trailing: String? = null) {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        r.addView(tv(text, 14f, C.text, true))
        if (trailing != null) {
            val t = tv(trailing, 11.5f, C.muted)
            t.gravity = Gravity.END
            r.addView(t, lp(0, WRAP, 1f))
        }
        content.addView(r, lp(MATCH, WRAP, 0f, 2, 20, 2, 9))
    }

    private fun miniStat(value: String, label: String, color: Int): View {
        val c = card(12).apply { setPadding(dp(12), dp(11), dp(12), dp(10)) }
        c.addView(tv(value, 20f, color, true))
        c.addView(tv(label, 11f, C.muted), lp(WRAP, WRAP, 0f, 0, 2, 0, 0))
        return c
    }

    private fun statCard(value: String, label: String, color: Int): View {
        val c = card(12).apply { setPadding(dp(12), dp(12), dp(12), dp(11)) }
        c.addView(tv(value, 21f, color, true))
        c.addView(tv(label, 10.5f, C.muted), lp(WRAP, WRAP, 0f, 0, 3, 0, 0))
        return c
    }

    private fun emptyBox(title: String, sub: String): View {
        val c = card(16, Color.TRANSPARENT, C.lineStrong).apply {
            setPadding(dp(20), dp(32), dp(20), dp(32))
        }
        c.addView(tv(title, 14f, C.text, true).apply { gravity = Gravity.CENTER }, lp(MATCH, WRAP))
        if (sub.isNotEmpty()) c.addView(
            tv(sub, 12f, C.muted).apply { gravity = Gravity.CENTER },
            lp(MATCH, WRAP, 0f, 0, 6, 0, 0)
        )
        c.layoutParams = lp(MATCH, WRAP)
        return c
    }

    private fun group(title: String): LinearLayout {
        content.addView(
            tv(title, 11f, C.muted).apply {
                letterSpacing = 0.1f
                setPadding(dp(2), dp(16), 0, dp(8))
            }
        )
        val c = card(16).apply { setPadding(dp(14), dp(2), dp(14), dp(2)) }
        content.addView(c, lp(MATCH, WRAP, 0f, 0, 0, 0, 4))
        return c
    }

    private fun row2(
        g: LinearLayout, title: String, sub: String?, control: View?, first: Boolean = false
    ): LinearLayout {
        if (!first && g.childCount > 0) g.addView(vline(C.line), lp(MATCH, 1))
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(12))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(tv(title, 13.5f, C.text))
        if (sub != null) col.addView(tv(sub, 11f, C.muted).apply { setLineSpacing(dp(2).toFloat(), 1f) }, lp(WRAP, WRAP, 0f, 0, 3, 0, 0))
        r.addView(col, lp(0, WRAP, 1f))
        if (control != null) r.addView(control, lp(WRAP, WRAP, 0f, 10, 0, 0, 0))
        g.addView(r)
        return r
    }

    private fun switchRow(
        g: LinearLayout, title: String, sub: String, value: Boolean,
        first: Boolean = false, onChange: (Boolean) -> Unit
    ) {
        val sw = Switch(this).apply {
            isChecked = value
            setOnCheckedChangeListener { _, checked -> onChange(checked) }
        }
        row2(g, title, sub, sw, first)
    }

    private fun permissionRow(
        g: LinearLayout, title: String, sub: String, ok: Boolean, btn: String,
        first: Boolean = false, onClick: () -> Unit
    ) {
        val control = actionBtn(if (ok) "已就绪" else btn, if (ok) C.mint else C.amber, if (ok) shade(C.mint, 26) else shade(C.amber, 26)).apply {
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setOnClickListener { onClick() }
        }
        row2(g, title, sub, control, first)
    }

    private fun timeText(value: String, onChange: (String) -> Unit): TextView {
        val t = tv(value, 13f, C.mint, true)
        t.setPadding(dp(10), dp(6), dp(10), dp(6))
        t.background = roundBg(C.surface2, 8)
        t.isClickable = true
        t.setOnClickListener {
            val cur = Store.parseTime(value)
            TimePickerDialog(this, { _, h, m ->
                onChange(String.format("%02d:%02d", h, m))
            }, cur.hour, cur.minute, true).show()
        }
        return t
    }

    private fun chip(status: String, label: String): TextView {
        val fg: Int
        val bg: Int
        when (status) {
            "taken" -> { fg = C.mint; bg = shade(C.mint, 34) }
            "pending" -> { fg = C.amber; bg = shade(C.amber, 40) }
            "snoozed" -> { fg = C.blue; bg = shade(C.blue, 34) }
            "missed" -> { fg = C.red; bg = shade(C.red, 34) }
            "skipped" -> { fg = C.muted; bg = shade(C.muted, 30) }
            else -> { fg = C.muted; bg = Color.TRANSPARENT }
        }
        return TextView(this).apply {
            text = label
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTextColor(fg)
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = roundBg(bg, 999)
            includeFontPadding = false
        }
    }

    private fun chipLabel(status: String, log: DoseLog?, dose: Dose): String = when (status) {
        "taken" -> if (log != null && log.takenAt > 0)
            "已服 " + Instant.ofEpochMilli(log.takenAt).atZone(ZoneId.systemDefault()).toLocalTime().format(Store.TF)
        else "已服"
        "skipped" -> "已跳过"
        "pending" -> "待确认"
        "snoozed" -> "推迟至 " + Instant.ofEpochMilli(Store.snoozes[dose.key] ?: 0L)
            .atZone(ZoneId.systemDefault()).toLocalTime().format(Store.TF)
        "missed" -> "未记录"
        else -> "待提醒"
    }

    /* ======================= 文案 ======================= */

    private fun scheduleText(m: Med): String {
        val t = m.times.joinToString(" / ")
        return when (m.schedType) {
            "prn" -> "按需服用"
            "daily" -> "每天 $t"
            "weekly" -> "每周" + m.weekdays.sorted().joinToString("") { Store.WEEK[it] } + " $t"
            "interval" -> "每 ${m.intervalDays} 天 $t"
            "hourly" -> "每 ${m.everyHours} 小时一次"
            else -> "未设置"
        }
    }

    private fun daysText(info: MedInfo): String = when {
        info.expired -> "已过期"
        !info.daysLeft.isFinite() -> "按需"
        info.daysLeft < 1 -> "不足 1 天"
        else -> "约 ${info.daysLeft.toInt()} 天"
    }

    private fun overdueText(at: LocalDateTime): String {
        val mins = Duration.between(at, LocalDateTime.now()).toMinutes()
        return when {
            mins < 1 -> "刚刚"
            mins < 60 -> "$mins 分钟"
            mins < 1440 -> "${mins / 60} 小时 ${mins % 60} 分"
            else -> "${mins / 1440} 天"
        }
    }

    private fun greeting(): String {
        val h = LocalTime.now().hour
        return when {
            h < 5 -> "夜深了"
            h < 9 -> "早上好"
            h < 12 -> "上午好"
            h < 14 -> "中午好"
            h < 18 -> "下午好"
            h < 23 -> "晚上好"
            else -> "夜深了"
        }
    }

    /* ======================= 交互 ======================= */

    /** 进度卡主按钮：一剂直接打卡；多剂弹出列表让用户选，避免误记。 */
    private fun confirmOpenDoses(doses: List<Dose>) {
        if (doses.isEmpty()) return
        if (doses.size == 1) { takeDose(doses[0].key); return }
        val labels = doses.map {
            "${it.time.format(Store.TF)}  ${it.med.name}  ${Store.fmtStock(it.med.doseAmount)}${it.med.doseUnit}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("记录了哪一剂？")
            .setItems(labels) { _, i -> takeDose(doses[i].key) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun takeDose(key: String) {
        val dose = Store.doseByKey(key) ?: return
        Store.take(key, source = "app") ?: return
        Notifier.cancel(this)
        toast("已记录 ${dose.time.format(Store.TF)} · 剩余 ${Store.fmtStock(dose.med.stock)}${dose.med.doseUnit}")
        afterChange()
    }

    private fun snoozeDialog(key: String) {
        val opts = arrayOf("5 分钟后", "10 分钟后", "30 分钟后", "1 小时后")
        val mins = intArrayOf(5, 10, 30, 60)
        AlertDialog.Builder(this)
            .setTitle("推迟多久？")
            .setItems(opts) { _, i ->
                Store.snoozeDose(key, mins[i])
                Notifier.cancel(this)
                toast("已推迟 ${mins[i]} 分钟")
                afterChange()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun skipDialog(key: String) {
        val reasons = arrayOf("忘记带药", "身体不适", "医生让停", "其他")
        AlertDialog.Builder(this)
            .setTitle("这一次不吃？")
            .setItems(reasons) { _, i ->
                Store.skip(key, reasons[i])
                Notifier.cancel(this)
                toast("已记为跳过，可随时补记")
                afterChange()
            }
            .setNegativeButton("再想想", null)
            .show()
    }

    private fun quickLogDialog(presetMedId: String?) {
        val meds = Store.activeMeds()
        if (meds.isEmpty()) { toast("先添加一种药品"); return }
        val names = meds.map { "${it.name}  ${Store.fmtStock(it.doseAmount)}${it.doseUnit}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("补记一次服药")
            .setItems(names) { _, i -> showQuickForm(meds[i]) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showQuickForm(m: Med) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        var date = LocalDate.now()
        var time = LocalTime.now()

        val dateTv = tv("${date.monthValue}月${date.dayOfMonth}日", 14f, C.mint, true).apply {
            setPadding(dp(10), dp(9), dp(10), dp(9))
            background = roundBg(C.surface2, 8, C.line)
            isClickable = true
            setOnClickListener {
                DatePickerDialog(this@MainActivity, { _, y, mo, d ->
                    date = LocalDate.of(y, mo + 1, d)
                    text = "${date.monthValue}月${date.dayOfMonth}日"
                }, date.year, date.monthValue - 1, date.dayOfMonth).show()
            }
        }
        val timeTv = tv(time.format(Store.TF), 14f, C.mint, true).apply {
            setPadding(dp(10), dp(9), dp(10), dp(9))
            background = roundBg(C.surface2, 8, C.line)
            isClickable = true
            setOnClickListener {
                TimePickerDialog(this@MainActivity, { _, h, mi ->
                    time = LocalTime.of(h, mi)
                    text = time.format(Store.TF)
                }, time.hour, time.minute, true).show()
            }
        }
        box.addView(tv("时间", 11.5f, C.muted))
        val rowTime = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(12))
        }
        rowTime.addView(dateTv)
        rowTime.addView(timeTv, lp(WRAP, WRAP, 0f, 8, 0, 0, 0))
        box.addView(rowTime)

        box.addView(tv("用量（${m.doseUnit}）", 11.5f, C.muted))
        val amount = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(Store.fmtStock(m.doseAmount))
            setTextColor(C.text)
            setHintTextColor(C.muted)
            backgroundTintList = android.content.res.ColorStateList.valueOf(C.mint)
        }
        box.addView(amount, lp(MATCH, WRAP, 0f, 0, 6, 0, 10))

        box.addView(tv("备注（可选）", 11.5f, C.muted))
        val note = EditText(this).apply {
            hint = "例如：早上的药忘了点"
            setTextColor(C.text)
            setHintTextColor(C.muted)
            backgroundTintList = android.content.res.ColorStateList.valueOf(C.mint)
        }
        box.addView(note, lp(MATCH, WRAP, 0f, 0, 6, 0, 4))

        AlertDialog.Builder(this)
            .setTitle(m.name)
            .setView(box)
            .setPositiveButton("保存记录") { _, _ ->
                val amt = amount.text.toString().toDoubleOrNull() ?: m.doseAmount
                val millis = date.atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                Store.manualLog(m.id, millis, amt, note.text.toString().trim())
                toast("已补记")
                afterChange()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun buyDialog(m: Med) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        box.addView(tv("当前库存 ${Store.fmtStock(m.stock)}${m.doseUnit}，按用量约 ${daysText(Store.medInfo(m))}", 12f, C.muted))
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText("${Store.suggestQty(m)}")
            setTextColor(C.text)
            backgroundTintList = android.content.res.ColorStateList.valueOf(C.mint)
        }
        box.addView(input, lp(MATCH, WRAP, 0f, 0, dp(8), 0, 0))
        AlertDialog.Builder(this)
            .setTitle("补货入库（${m.doseUnit}）")
            .setView(box)
            .setPositiveButton("确认") { _, _ ->
                val n = input.text.toString().toDoubleOrNull() ?: 0.0
                if (n > 0) {
                    Store.purchase(m.id, n)
                    toast("已入库 ${Store.fmtStock(n)}${m.doseUnit}")
                    afterChange()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun medDetailDialog(m: Med) {
        val info = Store.medInfo(m)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), 0)
        }
        fun line(k: String, v: String) {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(6), 0, dp(6))
            }
            r.addView(tv(k, 11.5f, C.muted).apply { width = dp(52) })
            r.addView(tv(v, 13f, C.text), lp(0, WRAP, 1f))
            box.addView(r)
        }
        line("用法", "${Store.fmtStock(m.doseAmount)}${m.doseUnit} · ${m.food}")
        line("频率", scheduleText(m))
        line("剩余", "${Store.fmtStock(m.stock)}${m.doseUnit}（${daysText(info)}）")
        line("有效期", if (m.expiry.isEmpty()) "未填" else m.expiry + (info.expDays?.let { "（${if (it >= 0) "$it 天" else "已过期"}）" } ?: ""))
        line("用途", if (m.purpose.isEmpty()) "—" else m.purpose)
        if (m.notes.isNotEmpty()) {
            box.addView(tv(m.notes, 12f, C.text2).apply {
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = roundBg(shade(C.blue, 22), 10, shade(C.blue, 50))
            }, lp(MATCH, WRAP, 0f, 0, dp(12), 0, 0))
        }

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(14), 0, 0)
        }
        actions.addView(blockBtn("编辑", C.onMint, C.mint).apply {
            setOnClickListener {
                startActivity(Intent(this@MainActivity, MedEditActivity::class.java).putExtra("id", m.id))
            }
        }, lp(0, WRAP, 1f))
        actions.addView(blockBtn("补货", C.text, C.surface2, C.line).apply {
            setOnClickListener { buyDialog(m) }
        }, lp(0, WRAP, 1f, 8, 0, 0, 0))
        actions.addView(blockBtn("记一次", C.text, C.surface2, C.line).apply {
            setOnClickListener { showQuickForm(m) }
        }, lp(0, WRAP, 1f, 8, 0, 0, 0))
        box.addView(actions)

        val more = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        more.addView(actionBtn(if (m.archived) "恢复" else "停用", C.text2, Color.TRANSPARENT, C.lineStrong).apply {
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setOnClickListener { Store.archive(m.id, !m.archived); afterChange() }
        }, lp(0, WRAP, 1f))
        more.addView(actionBtn("删除", C.red, Color.TRANSPARENT, shade(C.red, 60)).apply {
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage("删除 ${m.name} 及其记录？")
                    .setPositiveButton("删除") { _, _ -> Store.deleteMed(m.id); afterChange() }
                    .setNegativeButton("取消", null).show()
            }
        }, lp(0, WRAP, 1f, 8, 0, 0, 0))
        box.addView(more)

        AlertDialog.Builder(this).setView(box).setNegativeButton("关闭", null).show()
    }

    private fun testAlarm() {
        val dose = Store.pendingDoses().firstOrNull() ?: Store.nextDose()
        if (dose == null) { toast("先添加一种药品"); return }
        val ok = Notifier.showDose(this, dose, 1)
        val head = if (ok) {
            val warn = Notifier.permissionWarning
            if (warn == null) {
                "✅ 通知已提交给系统。请下拉通知栏查看，应该能看到带三个按钮的卡片。"
            } else {
                "⚠ 通知已提交，但发现权限问题：$warn。系统可能不会显示它。"
            }
        } else {
            "❌ 通知发送失败：${Notifier.lastError ?: "未知原因"}"
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(20), dp(22), dp(8))
        }
        box.addView(tv(head, 14f, if (ok) C.mint else C.red, true))
        box.addView(tv(Notifier.diagnose(this), 12.5f, C.text2).apply {
            setPadding(0, dp(14), 0, 0)
            setLineSpacing(dp(4).toFloat(), 1f)
        })
        box.addView(
            tv("如果显示「已发出」但通知栏看不到，去 设置 → 通知与控制中心 → 应用通知 → 记得吃药，确认总开关和「吃药提醒」类别都是开启且非静默。",
                11.5f, C.muted).apply {
                setPadding(0, dp(14), 0, 0)
                setLineSpacing(dp(3).toFloat(), 1f)
            }
        )
        AlertDialog.Builder(this)
            .setTitle("提醒自检")
            .setView(box)
            .setPositiveButton("知道了", null)
            .setNeutralButton("再试一次") { _, _ -> testAlarm() }
            .show()
    }

    private fun afterChange() {
        Alarms.reconcile(this)
        render()
    }

    /* ======================= 备份文件 ======================= */

    private var exportBroken = false

    private fun appVersion(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "1.2"
    }.getOrDefault("1.2")

    private fun backupFileName(broken: Boolean): String {
        val d = LocalDate.now().toString().replace("-", "")
        val t = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HHmm"))
        return "med-reminder-$d-$t" + (if (broken) "-broken" else "") + ".json"
    }

    private fun exportToFile(broken: Boolean) {
        exportBroken = broken
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, backupFileName(broken))
        }
        runCatching { startActivityForResult(i, REQ_EXPORT) }
            .onFailure { toast("没有可用的文件选择器，请用剪贴板导出") }
    }

    private fun importFromFile() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES,
                arrayOf("application/json", "text/plain", "application/octet-stream"))
        }
        runCatching { startActivityForResult(i, REQ_IMPORT) }
            .onFailure { toast("没有可用的文件选择器") }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_EXPORT -> {
                val text = (if (exportBroken) Store.brokenBackup() else Store.exportBackup()) ?: ""
                if (text.isEmpty()) { toast("没有可导出的内容"); return }
                runCatching {
                    contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                        ?: throw IllegalStateException("无法写入所选位置")
                }.onSuccess {
                    val kb = Math.max(1, text.toByteArray(Charsets.UTF_8).size / 1024)
                    toast("已导出 $kb KB")
                }.onFailure { toast("导出失败：" + (it.message ?: "未知错误")) }
            }
            REQ_IMPORT -> {
                val text = runCatching {
                    contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull()
                if (text.isNullOrBlank()) { toast("读取文件失败"); return }
                AlertDialog.Builder(this)
                    .setTitle("从备份恢复")
                    .setMessage("将用文件内容覆盖当前全部药品、记录与设置，确定继续？")
                    .setPositiveButton("覆盖恢复") { _, _ ->
                        runCatching { Store.importBackup(text) }
                            .onSuccess {
                                afterChange()
                                toast("已恢复 ${it.first} 种药品、${it.second} 条记录")
                            }
                            .onFailure { toast("恢复失败：" + (it.message ?: "文件格式不对")) }
                    }
                    .setNegativeButton("取消", null)
                    .show()
            }
        }
    }

    /* ======================= 系统跳转 ======================= */

    private val REPO_URL = "https://github.com/Domain/med-reminder"

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { toast("没有可用的浏览器") }
    }

    private fun showLicense() {
        val text = runCatching {
            resources.openRawResource(R.raw.license).bufferedReader().use { it.readText() }
        }.getOrDefault("MIT License\n\nCopyright (c) 2026 Domain")
        val body = TextView(this).apply {
            setText(text)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(C.text2)
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(dp(18), dp(12), dp(18), dp(12))
        }
        val sv = ScrollView(this).apply { addView(body, lp(MATCH, WRAP)) }
        AlertDialog.Builder(this)
            .setTitle("MIT License")
            .setView(sv)
            .setPositiveButton("知道了", null)
            .show()
    }

    /* ======================= 自动更新 ======================= */

    private var updateBusy = false

    /** 设置页手动点「检查更新」 */
    private fun manualCheckUpdate() {
        if (updateBusy) { toast("正在检查，请稍候"); return }
        updateBusy = true
        toast("正在检查更新…")
        Updater.check(this) { r ->
            updateBusy = false
            if (isFinishing || isDestroyed) return@check
            val rel = r.release
            if (rel == null) {
                AlertDialog.Builder(this)
                    .setTitle("检查失败")
                    .setMessage(r.error ?: "未知错误")
                    .setPositiveButton("知道了", null)
                    .show()
                return@check
            }
            if (!Updater.isNewer(rel.version, appVersion())) {
                AlertDialog.Builder(this)
                    .setTitle("已是最新版本")
                    .setMessage("当前 ${appVersion()}，GitHub 上最新为 ${rel.tag}。")
                    .setPositiveButton("知道了", null)
                    .show()
                return@check
            }
            showUpdateDialog(rel, auto = false)
        }
    }

    /** 启动后静默检查，有新版才出声 */
    private fun autoCheckUpdate() {
        if (!Store.autoUpdate) return
        if (!Updater.shouldAutoCheck(this)) return
        Updater.markChecked(this)
        Updater.check(this) { r ->
            val rel = r.release ?: return@check
            if (!Updater.isNewer(rel.version, appVersion())) return@check
            if (isFinishing || isDestroyed) return@check
            showUpdateDialog(rel, auto = true)
        }
    }

    private fun showUpdateDialog(rel: Updater.Release, auto: Boolean) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(4))
        }
        val sizeTxt = if (rel.apkSize > 0) " · ${"%.1f".format(rel.apkSize / 1048576.0)} MB" else ""
        box.addView(tv("${appVersion()} → ${rel.version}$sizeTxt", 13f, C.mint, true))

        val notes = if (rel.notes.isEmpty()) "这个版本没有附带更新说明。" else rel.notes
        val body = TextView(this).apply {
            text = notes
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(C.text2)
            setLineSpacing(dp(4).toFloat(), 1f)
        }
        val sv = ScrollView(this).apply { addView(body, lp(MATCH, WRAP)) }
        val long = notes.length > 320 || notes.count { it == '\n' } > 9
        box.addView(sv, lp(MATCH, if (long) dp(220) else WRAP).also { it.topMargin = dp(12) })

        val dlg = AlertDialog.Builder(this)
            .setTitle(if (auto) "发现新版本 ${rel.tag}" else "可更新到 ${rel.version}")
            .setView(box)
            .setPositiveButton("立即更新", null)
            .setNegativeButton("稍后", null)
            .create()
        dlg.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            dlg.dismiss()
            startDownload(rel)
        }
    }

    private fun startDownload(rel: Updater.Release) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(4))
        }
        val pct = tv("0%", 15f, C.text, true)
        val bar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
            .apply { max = 100; progress = 0 }
        box.addView(pct)
        box.addView(bar, lp(MATCH, WRAP).also { it.topMargin = dp(10) })
        box.addView(
            tv("正在从 GitHub 下载 ${rel.tag}，请勿退出", 11.5f, C.muted),
            lp(MATCH, WRAP).also { it.topMargin = dp(10) }
        )

        var cancelled = false
        val dlg = AlertDialog.Builder(this)
            .setTitle("下载更新")
            .setView(box)
            .setCancelable(false)
            .setNegativeButton("取消") { _, _ -> cancelled = true }
            .create()
        dlg.show()

        Updater.download(
            this, rel,
            onProgress = { p -> pct.text = "$p%"; bar.progress = p },
            cb = cb@{ file, err ->
                runCatching { if (dlg.isShowing) dlg.dismiss() }
                if (cancelled || isFinishing || isDestroyed) return@cb
                if (file == null) {
                    AlertDialog.Builder(this)
                        .setTitle("下载失败")
                        .setMessage(err ?: "未知错误")
                        .setPositiveButton("知道了", null)
                        .show()
                    return@cb
                }
                val msg = Updater.install(this, file)
                if (msg != null) toast(msg)
            }
        )
    }

    private fun openAppSettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }.onFailure { toast("无法打开系统设置") }
    }

    private fun openMiFitness() {
        for (p in listOf("com.xiaomi.hm.health", "com.mi.health")) {
            val i = packageManager.getLaunchIntentForPackage(p)
            if (i != null) { startActivity(i); return }
        }
        toast("未安装小米运动健康，请先在应用商店安装")
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun lp(
        w: Int = WRAP, h: Int = WRAP, weight: Float = 0f,
        left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0
    ): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(w, h, weight)
        p.setMargins(dp(left), dp(top), dp(right), dp(bottom))
        return p
    }
}
