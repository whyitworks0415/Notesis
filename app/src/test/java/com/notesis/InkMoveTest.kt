package com.notesis

import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Test

class InkMoveTest {
    @Test fun wetStartPreservesAQuickOutAndBackInsideTheFirstBatch() {
        val x = floatArrayOf(0.01f, 0.2f, 3f, 0f)
        val y = floatArrayOf(0f, 0f, 2f, 0f)
        fun start(n: Int) = wetStartIndex(n, 0f, 0f, 5L, 0.2f, { x[it] }, { y[it] }, { 6L + it })
        assertEquals(-1, start(1))
        assertEquals(1, start(4))
    }

    @Test fun stationaryStartsExpireAndSingleMovesNeedNoTrimming() {
        assertEquals(0, wetStartIndex(1, 5f, 5f, 100L, 0.15f, { 5f }, { 4f }, { 101L }))
        assertEquals(1, wetStartIndex(2, 5f, 5f, 100L, 0.15f,
            { 5f }, { 5f }, { 100L + STATIONARY_START_MS + it }))
    }

    @Test fun flippedEraserUsesThePenPath() {
        assertTrue(isPenTool(MotionEvent.TOOL_TYPE_ERASER))
        assertTrue(isPenTool(MotionEvent.TOOL_TYPE_STYLUS))
        assertFalse(isPenTool(MotionEvent.TOOL_TYPE_FINGER))
        assertFalse(isPenTool(MotionEvent.TOOL_TYPE_MOUSE))
    }
}
