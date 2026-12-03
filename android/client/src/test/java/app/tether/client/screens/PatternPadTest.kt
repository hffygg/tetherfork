package app.tether.client.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import app.tether.client.ui.PatternPad
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment

/** The remote screen's pattern pad: what a finger drawn over its 3×3 dots reports, as the phone's lock screen counts it. */
@RunWith(ScreenRunner::class)
class PatternPadTest {
    private val drawn = ArrayList<String>()

    private fun pad(): PatternPad = PatternPad(RuntimeEnvironment.getApplication()) { drawn += it }.apply {
        measure(View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY))
        layout(0, 0, measuredWidth, measuredHeight)
    }

    /** The centre of dot [d] (1-9, row by row) on a pad [size] wide. */
    private fun at(d: Int, size: Int): Pair<Float, Float> {
        val cell = size / 3f
        return cell * ((d - 1) % 3 + 0.5f) to cell * ((d - 1) / 3 + 0.5f)
    }

    /** A finger put down on the first dot, moved over the others and lifted on the last. */
    private fun swipe(p: PatternPad, vararg dots: Int) {
        val t = SystemClock.uptimeMillis()
        fun send(action: Int, d: Int) {
            val (x, y) = at(d, p.width)
            MotionEvent.obtain(t, t, action, x, y, 0).also { p.onTouchEvent(it); it.recycle() }
        }
        send(MotionEvent.ACTION_DOWN, dots.first())
        for (d in dots.drop(1)) send(MotionEvent.ACTION_MOVE, d)
        // Drawn mid-way, as the screen does while the finger moves (the line to the finger included).
        p.draw(Canvas(Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888)))
        send(MotionEvent.ACTION_UP, dots.last())
    }

    @Test fun aPatternIsReportedAsItsDots() {
        val p = pad()
        swipe(p, 1, 2, 3, 6, 9)
        assertEquals("12369", p.dots)
        assertEquals(listOf("12369"), drawn)
    }

    @Test fun aDotPassedOverBetweenTwoCountsAsOnTheLockScreen() {
        val p = pad()
        swipe(p, 1, 3, 9, 7)
        assertEquals("from 1 to 3 passes 2, 9 to 7 passes 8", "1236987", p.dots)
    }

    @Test fun fewerThanFourDotsIsNoPattern() {
        val p = pad()
        swipe(p, 5, 6, 9)
        assertEquals("", p.dots)
        assertEquals(listOf(""), drawn)
    }

    @Test fun eachNewDrawingStartsAfresh() {
        val p = pad()
        swipe(p, 1, 2, 3, 6)
        swipe(p, 7, 4, 1, 2)
        assertEquals("7412", p.dots)
        assertEquals(listOf("1236", "7412"), drawn)
    }

    @Test fun theSameDotTwiceCountsOnce() {
        val p = pad()
        swipe(p, 1, 2, 1, 4, 5)
        assertEquals("1245", p.dots)
    }

    @Test fun itIsSquareAndAtMostItsLargestSize() {
        val p = PatternPad(RuntimeEnvironment.getApplication()) {}
        p.measure(View.MeasureSpec.makeMeasureSpec(5000, View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(5000, View.MeasureSpec.AT_MOST))
        assertEquals(p.measuredWidth, p.measuredHeight)
        assert(p.measuredWidth < 5000) { "capped at 280 dp" }
    }
}
