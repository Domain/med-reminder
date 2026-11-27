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

object C {
    val bg = 0xFF080B10.toInt()
    val bgSoft = 0xFF0D1218.toInt()
    val surface = 0xFF131A23.toInt()
    val surface2 = 0xFF1A232E.toInt()
    val line = 0x14FFFFFF
    val lineStrong = 0x24FFFFFF
    val text = 0xFFE9F0F8.toInt()
    val text2 = 0xFFA9B8C9.toInt()
    val muted = 0xFF77879A.toInt()
    val mint = 0xFF3DDC97.toInt()
    val blue = 0xFF5AA9FF.toInt()
    val amber = 0xFFFFB020.toInt()
    val red = 0xFFFF6B6B.toInt()
    val purple = 0xFFB98CFF.toInt()
    val onMint = 0xFF04231A.toInt()

    val palette = intArrayOf(0xFF4C9AFF.toInt(), 0xFF3DDC97.toInt(), 0xFFB98CFF.toInt(), 0xFFFFB020.toInt(), 0xFFFF6B8A.toInt(), 0xFF4DD0E1.toInt())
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
        strokeWidth = 8 * density
        color = 0x22FFFFFF
    }
    private val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 8 * density
        strokeCap = Paint.Cap.ROUND
        color = C.mint
        setShadowLayer(8f * density, 0f, 0f, 0x663DDC97)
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
