package com.inscode.zerotap.agent.accessibility

import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Two fingers on a diagonal around ([x], [y]), each going from [from] to [to] pixels away from it
 * along both axes, [times] times over.
 */
internal class PinchPath(val x: Float, val y: Float, val from: Float, val to: Float, val times: Int) {

    companion object {

        /** The pinches that zoom by [factor], or null when the point leaves no room for two fingers. */
        fun plan(x: Int, y: Int, factor: Float, width: Int, height: Int): PinchPath? {
            val room = min(min(x, width - x), min(y, height - y)) - width * EDGE
            val wide = min(room, width * WIDE)
            val close = width * CLOSE
            if (wide < close * LEAST_STRETCH) return null
            val wanted = factor.coerceIn(1 / MOST, MOST)
            val stretch = max(wanted, 1 / wanted)
            val times = max(1, ceil(ln(stretch) / ln(wide / close) - ROUNDING).toInt())
            val near = wide / stretch.pow(1f / times)
            return if (wanted >= 1f) PinchPath(x.toFloat(), y.toFloat(), near, wide, times) else PinchPath(x.toFloat(), y.toFloat(), wide, near, times)
        }

        /** Shares of the screen's width. Beyond [EDGE] a finger would start the phone's own edge gestures. */
        private const val EDGE = 0.05f
        private const val WIDE = 0.36f
        /** Android ignores fingers closer than 27 mm, about 0.4 of a phone's width: 0.15 along each axis. */
        private const val CLOSE = 0.15f
        private const val LEAST_STRETCH = 1.3f
        private const val MOST = 8f
        private const val ROUNDING = 0.01f
    }
}
