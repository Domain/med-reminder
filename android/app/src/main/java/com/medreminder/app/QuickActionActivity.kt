package com.medreminder.app

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.Duration
import java.time.LocalDateTime

/**
 * 从系统下拉通知点进来的快捷操作面板。
 *
 * 通知里已经通过 addAction 放了三个按钮，但部分 ROM（尤其 MIUI / HyperOS）
 * 会把闹钟类通知的操作按钮折叠甚至隐藏。这里保证「点一下通知正文」就能
 * 直接已吃 / 推迟 / 跳过，不用再打开 App 找，也不依赖 ROM 是否渲染那些按钮。
 */
class QuickActionActivity : Activity() {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92f).toInt(),
            WRAP
        )
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val pending = Store.pendingDoses()
        if (pending.isEmpty()) {
            Notifier.cancel(this)
            finish()
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(16))
            background = box(0xFF111820.toInt(), 20)
        }

        root.addView(
            tv("该吃药了", 19f, C.text, true).apply { gravity = Gravity.CENTER },
            lp(MATCH, WRAP, bottom = 4)
        )
        root.addView(
            tv("点按钮直接处理，不用打开 App", 12f, C.muted).apply { gravity = Gravity.CENTER },
            lp(MATCH, WRAP, bottom = 16)
        )

        for (dose in pending) {
            root.addView(card(dose), lp(MATCH, WRAP, bottom = 10))
        }

        root.addView(
            tv("关闭 · 未确认的药剂会继续提醒", 11.5f, C.muted).apply {
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(10), dp(10), dp(4))
                isClickable = true
                setOnClickListener { finish() }
            },
            lp(MATCH, WRAP, top = 2)
        )

        setContentView(ScrollView(this).apply {
            addView(root, ViewGroup.LayoutParams(MATCH, WRAP))
        })
    }

    private fun card(dose: Dose): LinearLayout {
        val late = Duration.between(dose.at(), LocalDateTime.now()).toMinutes()
        val over = when {
            late < 1 -> "刚刚到点"
            late < 60 -> "已超时 $late 分钟"
            late < 1440 -> "已超时 ${late / 60} 小时 ${late % 60} 分"
            else -> "已超时 ${late / 1440} 天"
        }
        val tint = if (late > 30) C.red else C.amber
        val hide = Store.hideName

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = box(0xFF1A232E.toInt(), 16)

            addView(
                LinearLayout(this@QuickActionActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(
                        tv(over, 11f, tint, true).apply {
                            setPadding(dp(9), dp(4), dp(9), dp(4))
                            background = box(shade(tint, 38), 999)
                        },
                        lp(WRAP, WRAP)
                    )
                    addView(
                        tv("计划 ${dose.time.format(Store.TF)}", 11f, C.muted).apply {
                            gravity = Gravity.END
                        },
                        lp(0, WRAP, 1f)
                    )
                },
                lp(MATCH, WRAP, bottom = 8)
            )

            addView(
                tv(
                    if (hide) "该吃药了 · 具体药品已隐藏" else dose.med.name,
                    21f, C.text, true
                ),
                lp(MATCH, WRAP, bottom = 12)
            )

            // 已吃了：主按钮
            addView(
                tv("已吃了", 16f, C.onMint, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(12), dp(13), dp(12), dp(13))
                    background = box(C.mint, 12)
                    isClickable = true
                    setOnClickListener { act(ActionReceiver.ACT_TAKE, dose.key) }
                },
                lp(MATCH, WRAP)
            )

            addView(
                LinearLayout(this@QuickActionActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    addView(
                        tv("推迟 10 分钟", 13f, C.text2).apply {
                            gravity = Gravity.CENTER
                            setPadding(dp(8), dp(11), dp(8), dp(11))
                            background = box(0x14FFFFFF, 12, 0x2AFFFFFF)
                            isClickable = true
                            setOnClickListener { act(ActionReceiver.ACT_SNOOZE, dose.key) }
                        },
                        lp(0, WRAP, 1f, right = 5)
                    )
                    addView(
                        tv("今天不吃", 13f, C.text2).apply {
                            gravity = Gravity.CENTER
                            setPadding(dp(8), dp(11), dp(8), dp(11))
                            background = box(0x14FFFFFF, 12, 0x2AFFFFFF)
                            isClickable = true
                            setOnClickListener { act(ActionReceiver.ACT_SKIP, dose.key) }
                        },
                        lp(0, WRAP, 1f, left = 5)
                    )
                },
                lp(MATCH, WRAP, top = 8)
            )
        }
    }

    private fun act(action: String, key: String) {
        Store.init(this)
        when (action) {
            ActionReceiver.ACT_TAKE -> Store.take(key, source = "shade")
            ActionReceiver.ACT_SNOOZE -> Store.snoozeDose(key, 10)
            ActionReceiver.ACT_SKIP -> Store.skip(key, "下拉通知跳过")
        }
        Alarms.clearNagMark(this, key)
        Notifier.cancel(this)
        Alarms.reconcile(this)
        render()
    }

    private fun box(fill: Int, radius: Int, stroke: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radius).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    private fun dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density).toInt()

    private fun tv(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, size)
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
        }

    private fun lp(
        w: Int = WRAP, h: Int = WRAP, weight: Float = 0f,
        left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0
    ): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h, weight).apply {
        setMargins(dp(left), dp(top), dp(right), dp(bottom))
    }
}
