package com.medreminder.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.min

/**
 * 全局配色 token。由 C.applyTheme() 按当前主题重写，界面里所有 C.xxx 自动跟随。
 * 通知栏自定义布局走的是固定 drawable，不读这里，所以提醒卡片在两种主题下都保持深色高对比。
 */
object C {
    var dark = true

    var bg = 0
    var bgSoft = 0
    var surface = 0
    var surface2 = 0
    var line = 0
    var lineStrong = 0
    var text = 0
    var text2 = 0
    var muted = 0
    var mint = 0
    var mintInk = 0
    var mintDim = 0
    var blue = 0
    var blueDim = 0
    var amber = 0
    var amberDim = 0
    var red = 0
    var redDim = 0
    var purple = 0
    var onMint = 0

    var palette = intArrayOf()

    init { applyTheme(true) }

    /** dark=true 星夜（深色）；false 晨光（浅色） */
    fun applyTheme(darkMode: Boolean) {
        dark = darkMode
        if (darkMode) {
            bg = 0xFF0B0F16.toInt()
            bgSoft = 0xFF111823.toInt()
            surface = 0xFF151E2B.toInt()
            surface2 = 0xFF1D2836.toInt()
            line = 0x16FFFFFF
            lineStrong = 0x2CFFFFFF
            text = 0xFFEDF3FA.toInt()
            text2 = 0xFFA9BACD.toInt()
            muted = 0xFF7C8FA6.toInt()
            mint = 0xFF3DDC97.toInt()
            mintInk = 0xFF05291D.toInt()
            mintDim = 0x243DDC97.toInt()
            blue = 0xFF5AA9FF.toInt()
            blueDim = 0x215AA9FF.toInt()
            amber = 0xFFF5B841.toInt()
            amberDim = 0x21F5B841.toInt()
            red = 0xFFFF6B7A.toInt()
            redDim = 0x21FF6B7A.toInt()
            purple = 0xFFB98CFF.toInt()
            onMint = 0xFF05291D.toInt()
            palette = intArrayOf(
                0xFF4C9AFF.toInt(), 0xFF3DDC97.toInt(), 0xFFB98CFF.toInt(),
                0xFFFFB020.toInt(), 0xFFFF6B8A.toInt(), 0xFF4DD0E1.toInt()
            )
        } else {
            bg = 0xFFF3F6FA.toInt()
            bgSoft = 0xFFFFFFFF.toInt()
            surface = 0xFFFFFFFF.toInt()
            surface2 = 0xFFEEF3F8.toInt()
            line = 0x1712323E
            lineStrong = 0x2E12323E
            text = 0xFF13273A.toInt()
            text2 = 0xFF4C6377.toInt()
            muted = 0xFF7E92A6.toInt()
            mint = 0xFF12A873.toInt()
            mintInk = 0xFFFFFFFF.toInt()
            mintDim = 0x1F12A873.toInt()
            blue = 0xFF2E86DE.toInt()
            blueDim = 0x1C2E86DE.toInt()
            amber = 0xFFC9860A.toInt()
            amberDim = 0x1CC9860A.toInt()
            red = 0xFFDC4451.toInt()
            redDim = 0x1ADC4451.toInt()
            purple = 0xFF8B5CF6.toInt()
            onMint = 0xFFFFFFFF.toInt()
            palette = intArrayOf(
                0xFF2E86DE.toInt(), 0xFF12A873.toInt(), 0xFF8B5CF6.toInt(),
                0xFFC9860A.toInt(), 0xFFDC5B70.toInt(), 0xFF1597A6.toInt()
            )
        }
    }
}

fun Context.dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density).toInt()

fun Context.sp(v: Number): Float = TypedValue.applyDimension(
    TypedValue.COMPLEX_UNIT_SP, v.toFloat(), resources.displayMetrics
)

fun Context.roundBg(color: Int, radiusDp: Number, stroke: Int = 0, strokeWidthDp: Number = 1): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp).toFloat()
        setColor(color)
        if (stroke != 0) setStroke(dp(strokeWidthDp), stroke)
    }

fun Context.tv(text: CharSequence, size: Float, color: Int = C.text, bold: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        if (bold) setTypeface(Typeface.DEFAULT_BOLD)
        includeFontPadding = false
        // 竖向 LinearLayout 的默认布局参数是 MATCH_PARENT，会让文字被拉满整宽、
        // 靠左起始，父容器的 gravity=CENTER 也失效。这里显式用 WRAP_CONTENT。
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }

fun Context.vline(color: Int = C.line, height: Int = 1): View = View(this).apply {
    setBackgroundColor(color)
    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(height))
}

fun Context.hspacer(w: Number): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(dp(w), 1)
}

fun Context.vspacer(h: Number): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(h))
}

fun Context.card(radius: Number = 18, color: Int = C.surface, stroke: Int = C.line): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundBg(color, radius, stroke)
    }

fun Context.pill(text: String, fg: Int, bg: Int, size: Float = 11f): TextView = TextView(this).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
    setTextColor(fg)
    setPadding(dp(9), dp(3), dp(9), dp(3))
    background = roundBg(bg, 999)
    includeFontPadding = false
    gravity = Gravity.CENTER
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )
}

fun Context.actionBtn(label: String, fg: Int, bg: Int, stroke: Int = 0, size: Float = 13f): TextView =
    TextView(this).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(fg)
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = roundBg(bg, 999, stroke)
        isClickable = true
        isFocusable = true
    }

fun Context.blockBtn(label: String, fg: Int, bg: Int, stroke: Int = 0, size: Float = 14f, bold: Boolean = true): TextView =
    TextView(this).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(fg)
        if (bold) setTypeface(Typeface.DEFAULT_BOLD)
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(13), dp(12), dp(13))
        background = roundBg(bg, 12, stroke)
        isClickable = true
        isFocusable = true
    }

/** 今日完成度圆环 */
class RingView(ctx: Context) : View(ctx) {
    var progress: Float = 0f
        set(v) { field = v; invalidate() }
    private val density = resources.displayMetrics.density
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 9 * density
    }
    private val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 9 * density
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = (96 * density).toInt()
        setMeasuredDimension(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val pad = 10 * density
        rect.set(pad, pad, w - pad, w - pad)
        val radius = min(rect.width(), rect.height()) / 2f
        bgPaint.color = C.line
        fgPaint.color = C.mint
        // 发光只在深色主题开启：浅色底上薄荷绿描边本身够清晰，无需 shadow
        if (C.dark) fgPaint.setShadowLayer(7f * density, 0f, 0f, C.mintDim)
        else fgPaint.clearShadowLayer()
        canvas.drawCircle(w / 2f, w / 2f, radius, bgPaint)
        val sweep = 360f * progress.coerceIn(0f, 1f)
        if (sweep > 0f) canvas.drawArc(rect, -90f, sweep, false, fgPaint)
    }
}

fun medColorChip(ctx: Context, color: Int): View = View(ctx).apply {
    background = ctx.roundBg(color, 3)
    layoutParams = LinearLayout.LayoutParams(ctx.dp(9), ctx.dp(9))
}

fun shade(color: Int, alpha: Int): Int = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
