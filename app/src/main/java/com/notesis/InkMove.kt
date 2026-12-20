package com.notesis

import android.view.MotionEvent

/** First real movement in a batched MOVE, even when the tip has already returned to contact. */
internal inline fun wetStartIndex(
    count: Int, startX: Float, startY: Float, startTime: Long, threshold: Float,
    x: (Int) -> Float, y: (Int) -> Float, time: (Int) -> Long,
): Int {
    val radiusSquared = threshold * threshold
    for (i in 0 until count) {
        if (time(i) - startTime > STATIONARY_START_MS) return i
        val dx = x(i) - startX
        val dy = y(i) - startY
        if (dx * dx + dy * dy >= radiusSquared) return i
    }
    return -1
}

internal fun isPenTool(tool: Int): Boolean =
    tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER

/**
 * Rebuild just the requested samples once. The last slot is the current point.
 * Android copies the coordinates on obtain/addBatch, so the caller's buffers
 * can serve every sample and the next event, including a pen above a resting hand.
 */
internal inline fun MotionEvent.copyInkSamples(
    properties: Array<MotionEvent.PointerProperties>,
    coordinates: Array<MotionEvent.PointerCoords>,
    first: Int = 0,
    last: Int = historySize,
    outputAction: Int = action,
    transform: (Long, Int) -> Unit,
): MotionEvent {
    val pointers = pointerCount
    val current = historySize
    for (i in 0 until pointers) getPointerProperties(i, properties[i])
    var result: MotionEvent? = null
    for (sample in first..last) {
        val time = if (sample == current) eventTime else getHistoricalEventTime(sample)
        for (i in 0 until pointers) {
            if (sample == current) getPointerCoords(i, coordinates[i])
            else getHistoricalPointerCoords(i, sample, coordinates[i])
        }
        transform(time, sample)
        if (result == null) {
            result = MotionEvent.obtain(
                downTime, time, outputAction, pointers, properties, coordinates, metaState,
                buttonState, xPrecision, yPrecision, deviceId, edgeFlags, source, flags,
            )
        } else {
            result.addBatch(time, coordinates, metaState)
        }
    }
    return checkNotNull(result)
}
