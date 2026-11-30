package app.tether.client.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import app.tether.client.R
import app.tether.client.screen.ScreenModel

/**
 * A 3×3 grid to draw the Android phone's unlock pattern on, as on its lock screen. [dots] is the pattern drawn (dots
 * 1-9 row by row, a dot passed over between two counted as the phone counts it), "" before one is drawn.
 */
class PatternPad(context: Context, private val onDrawn: (String) -> Unit) : View(context) {
    private val path = ArrayList<Int>()
    private var finger: Pair<Float, Float>? = null
    var dots = ""; private set

    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.col(R.color.muted) }
    private val on = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.col(R.color.accent) }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.col(R.color.accent); strokeWidth = context.dp(5).toFloat(); strokeCap = Paint.Cap.ROUND; alpha = 170
    }

    init { contentDescription = context.getString(R.string.screen_pattern_draw); isClickable = true }

    override fun onMeasure(w: Int, h: Int) {
        val size = minOf(MeasureSpec.getSize(w), context.dp(280))
        setMeasuredDimension(size, size)
    }

    private fun centre(d: Int): Pair<Float, Float> {
        val cell = width / 3f
        return cell * ((d - 1) % 3 + 0.5f) to cell * ((d - 1) / 3 + 0.5f)
    }

    /** The dot under (x, y), within a generous radius, or null. */
    private fun hit(x: Float, y: Float): Int? = (1..9).firstOrNull { d ->
        val (cx, cy) = centre(d); val r = width / 9f
        (x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { path.clear(); dots = ""; parent?.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_MOVE -> {}
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                finger = null
                dots = ScreenModel.patternDots(path)
                // As on a lock screen: fewer than four dots is not a pattern.
                if (dots.length < 4) { path.clear(); dots = "" }
                invalidate(); onDrawn(dots); return true
            }
            else -> return true
        }
        hit(e.x, e.y)?.let { d -> if (d !in path) { path += d; performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY) } }
        finger = e.x to e.y
        invalidate()
        return true
    }

    override fun onDraw(c: Canvas) {
        val shown = ScreenModel.patternDots(path).map { it - '0' }
        for (k in 1 until shown.size) {
            val (x0, y0) = centre(shown[k - 1]); val (x1, y1) = centre(shown[k]); c.drawLine(x0, y0, x1, y1, line)
        }
        val f = finger
        if (f != null && shown.isNotEmpty()) { val (x0, y0) = centre(shown.last()); c.drawLine(x0, y0, f.first, f.second, line) }
        for (d in 1..9) {
            val (x, y) = centre(d)
            c.drawCircle(x, y, context.dp(if (d in shown) 9 else 6).toFloat(), if (d in shown) on else dot)
        }
    }
}
