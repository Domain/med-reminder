package com.medreminder.app

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.time.Duration
import java.time.LocalDateTime

/** 锁屏/全屏提醒页：不确认就不会自动消失 */
class NagActivity : Activity() {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private var key: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        key = intent.getStringExtra("key")

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        (getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)
            ?.requestDismissKeyguard(this, null)

        render()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        key = intent.getStringExtra("key")
        render()
    }

    override fun onResume() {
        super.onResume()
        if (!::content.isInitialized) return
        val k = key
        if (k == null || Store.logFor(k) != null) { finish(); return }
        // 已经有更新的一条提醒时，切换到最新的
        val pending = Store.pendingDoses()
        if (pending.isNotEmpty() && pending.none { it.key == k }) {
            key = pending.first().key
            render()
        }
    }

    private lateinit var content: LinearLayout

    private fun render() {
        val dose = key?.let { Store.doseByKey(it) }
        if (dose == null) { finish(); return }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF070A0E.toInt())
            setPadding(dp(24), dp(30), dp(24), dp(26))
        }
        content = root

        val late = Duration.between(dose.at(), LocalDateTime.now()).toMinutes()
        val tint = if (late > 30) C.red else C.amber

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(tvView("第 ${nagCount(dose.key)} 次提醒", 11.5f, tint, true).apply {
            setPadding(dp(11), dp(5), dp(11), dp(5))
            background = roundBg(shade(tint, 40), 999)
        })
        top.addView(tvView("计划 ${dose.time.format(Store.TF)}", 11.5f, 0xFF8899AA.toInt()), lp(0, WRAP, 1f).also {
            it.gravity = Gravity.END
        })
        root.addView(top)

        /* 视觉主体 */
        val visual = FrameLayout(this)
        val pulse = View(this).apply { background = roundBg(shade(tint, 40), 999) }
        val size = dp(190)
        visual.addView(pulse, FrameLayout.LayoutParams(size, size).also { it.gravity = Gravity.CENTER })
        val ico = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundBg(0x14FFFFFF, 999, 0x33FFFFFF)
        }
        ico.addView(tvView("💊", 34f, C.text))
        visual.addView(ico, FrameLayout.LayoutParams(dp(96), dp(96)).also { it.gravity = Gravity.CENTER })
        root.addView(visual, lp(MATCH, dp(210)))

        /* 文案 */
        val over = when {
            late < 1 -> "刚刚到点"
            late < 60 -> "已超时 $late 分钟"
            late < 1440 -> "已超时 ${late / 60} 小时 ${late % 60} 分"
            else -> "已超时 ${late / 1440} 天"
        }
        // 隐私模式：锁屏是全屏公开可见的，这里不能出现药名、剂量、用法、备注
        val hide = Store.hideName

        root.addView(tvView(over, 12.5f, tint).apply { gravity = Gravity.CENTER }, lp(MATCH, WRAP))
        root.addView(
            tvView(if (hide) "该吃药了" else dose.med.name, 30f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                setLineSpacing(dp(4).toFloat(), 1f)
            },
            lp(MATCH, WRAP, 0f, 0, dp(10), 0, dp(8))
        )
        root.addView(
            tvView(
                if (hide) {
                    "具体药品已隐藏 · 打开 App 查看"
                } else {
                    "${Store.fmtStock(dose.med.doseAmount)}${dose.med.doseUnit} · ${dose.med.food}" +
                            if (dose.med.strength.isNotEmpty()) " · ${dose.med.strength}" else ""
                },
                14f, 0xB3FFFFFF.toInt()
            ).apply { gravity = Gravity.CENTER },
            lp(MATCH, WRAP)
        )
        if (!hide && dose.med.notes.isNotEmpty()) {
            root.addView(
                tvView(dose.med.notes, 12f, 0x88FFFFFF.toInt()).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    background = roundBg(0x0FFFFFFF, 10)
                },
                lp(WRAP, WRAP).also { it.gravity = Gravity.CENTER_HORIZONTAL; it.topMargin = dp(16) }
            )
        }

        root.addView(View(this), lp(MATCH, 0, 1f))

        /* 操作 */
        root.addView(tvView("我已经吃了", 18f, C.onMint, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(19), dp(16), dp(19))
            background = roundBg(C.mint, 16)
            isClickable = true
            setOnClickListener { take() }
        }, lp(MATCH, WRAP))

        val sub = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        sub.addView(tvView("推迟 10 分钟", 13.5f, 0xCCFFFFFF.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(14), dp(8), dp(14))
            background = roundBg(0x14FFFFFF, 13, 0x22FFFFFF)
            isClickable = true
            setOnClickListener { snooze() }
        }, lp(0, WRAP, 1f, 0, 0, 5, 0))
        sub.addView(tvView("今天不吃", 13.5f, 0xCCFFFFFF.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(14), dp(8), dp(14))
            background = roundBg(0x14FFFFFF, 13, 0x22FFFFFF)
            isClickable = true
            setOnClickListener { skip() }
        }, lp(0, WRAP, 1f, 5, 0, 0, 0))
        root.addView(sub)

        root.addView(
            tvView("每 ${Store.nagMin} 分钟重复提醒，直到你确认 · 关闭页面无效", 11f, 0x59FFFFFF)
                .apply { gravity = Gravity.CENTER },
            lp(MATCH, WRAP, 0f, 0, dp(14), 0, 0)
        )

        setContentView(root)
        pulse.alpha = 0.5f
        pulse.animate().scaleX(1.6f).scaleY(1.6f).alpha(0f).setDuration(2400).withEndAction {
            pulse.animate().scaleX(1f).scaleY(1f).alpha(0.5f).setDuration(1).start()
        }.start()
    }

    private fun take() {
        val k = key ?: return
        val dose = Store.doseByKey(k) ?: return
        Store.take(k, source = "fullscreen")
        Alarms.clearNagMark(this, k)
        Notifier.cancel(this)
        Alarms.reconcile(this)
        finish()
    }

    private fun snooze() {
        val k = key ?: return
        Store.snoozeDose(k, 10)
        Alarms.clearNagMark(this, k)
        Notifier.cancel(this)
        Alarms.reconcile(this)
        finish()
    }

    private fun skip() {
        val k = key ?: return
        Store.skip(k, "全屏提醒中选择跳过")
        Alarms.clearNagMark(this, k)
        Notifier.cancel(this)
        Alarms.reconcile(this)
        finish()
    }

    private fun nagCount(key: String): Int {
        val prefs = getSharedPreferences("nag_count", Context.MODE_PRIVATE)
        val n = prefs.getInt(key, 0) + 1
        prefs.edit().putInt(key, n).apply()
        return n
    }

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
            if (bold) setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
            includeFontPadding = false
        }
}
