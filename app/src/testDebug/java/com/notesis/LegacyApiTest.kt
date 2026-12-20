package com.notesis

import android.app.Activity
import android.view.MotionEvent
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The oldest Android versions the app installs on. What runs at start and in
 * the settings must not call something those versions do not have, and what
 * they cannot draw must fall away rather than fail.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 30, 31])
class LegacyApiTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test fun theRefreshRateIsReadWithoutAnApiTheVersionLacks() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        assertTrue(DisplayRate.refreshRate(activity) >= 1f)
        // The two frame watches that read it: starting and stopping them must not throw.
        MotionStats.start(activity)
        MotionStats.stop(activity)
        JankWatch.start(activity)
        JankWatch.stop(activity)
        PerfRecorder.start(activity, "test")
        PerfRecorder.stop(activity)
        PerfRecorder.report?.let { assertTrue(it.startsWith("Notesis performance recording")) }
        PerfRecorder.clear()
    }

    @Test fun strokesTakeThePlainestPathUnlessAnotherIsChosen() {
        context.getSharedPreferences("pens", Context.MODE_PRIVATE).edit().clear().commit()
        val store = PenStore(context)
        assertEquals(INK_PATH_AUTO, store.inkPath)
        assertTrue(store.compatWetInk)
        assertTrue(store.compatInkInWindow)
        // Echoing the switches back, as the note screen does, is not a choice.
        store.compatWetInk = true
        store.compatInkInWindow = true
        assertEquals(INK_PATH_AUTO, store.inkPath)
        store.inkPath = INK_PATH_FRONT
        assertEquals(false, store.compatWetInk)
    }

    @Test @Config(sdk = [29, 30, 31, 34])
    fun trimmedBatchKeepsTheStylusBesideAFingerAndDoesNotChangeTheSource() {
        val props = Array(2) { i -> MotionEvent.PointerProperties().apply {
            id = i + 5
            toolType = if (i == 0) MotionEvent.TOOL_TYPE_FINGER else MotionEvent.TOOL_TYPE_STYLUS
        } }
        val points = Array(2) { i -> MotionEvent.PointerCoords().apply {
            x = 10f + i
            y = 20f
            pressure = 0.25f
        } }
        val event = MotionEvent.obtain(10L, 11L, MotionEvent.ACTION_MOVE, 2, props, points, 0, 0,
            1f, 1f, 0, 0, android.view.InputDevice.SOURCE_STYLUS, 0)
        try {
            points[1].x = 13f
            event.addBatch(14L, points, 0)
            points[1].x = 11f
            event.addBatch(16L, points, 0)
            val copy = event.copyInkSamples(props, points, first = 1) { _, _ ->
                points[1].pressure = NEUTRAL_PRESSURE
            }
            try {
                assertEquals(1, copy.historySize)
                assertEquals(14L, copy.getHistoricalEventTime(0))
                assertEquals(16L, copy.eventTime)
                assertEquals(6, copy.getPointerId(1))
                assertEquals(MotionEvent.TOOL_TYPE_STYLUS, copy.getToolType(1))
                assertEquals(13f, copy.getHistoricalX(1, 0), 0f)
                assertEquals(11f, copy.getX(1), 0f)
                assertEquals(0.25f, copy.getPressure(0), 0f)
                assertEquals(NEUTRAL_PRESSURE, copy.getHistoricalPressure(1, 0), 0f)
                assertEquals(NEUTRAL_PRESSURE, copy.getPressure(1), 0f)
                assertEquals(0.25f, event.getPressure(1), 0f)
                assertEquals(2, event.historySize)
            } finally { copy.recycle() }
        } finally { event.recycle() }
    }

    @Test fun motionBlurIsNotBuiltWhereItCannotBeDrawn() {
        val effect = motionBlurEffect(BlurPart.POPUPS, 6000f, 6000f, 12f)
        if (android.os.Build.VERSION.SDK_INT < 31) assertNull(effect)
    }
}
