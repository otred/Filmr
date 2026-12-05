package com.filmr.tv.core.player

import android.app.Activity
import android.os.Build
import android.util.Log
import kotlin.math.abs

object FrameRateUtils {
    private const val TAG = "FrameRateUtils"
    private var originalModeId: Int? = null

    fun snapToStandardRate(fps: Float): Float {
        if (fps <= 0f) return fps
        return when {
            fps in 23.90f..23.988f -> 24000f / 1001f
            fps in 23.988f..24.1f -> 24f
            fps in 24.9f..25.1f -> 25f
            fps in 29.90f..29.985f -> 30000f / 1001f
            fps in 29.985f..30.1f -> 30f
            fps in 49.9f..50.1f -> 50f
            fps in 59.9f..59.97f -> 60000f / 1001f
            fps in 59.97f..60.1f -> 60f
            else -> fps
        }
    }

    fun matchFrameRate(activity: Activity, rawFps: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || rawFps <= 0f) return
        val window = activity.window ?: return
        val display = window.decorView.display ?: return
        val current = display.mode
        if (originalModeId == null) originalModeId = current.modeId

        val target = snapToStandardRate(rawFps)
        val sameResModes = display.supportedModes.filter {
            it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
        }
        val best = sameResModes.minByOrNull { abs(it.refreshRate - target) }
            ?.takeIf { abs(it.refreshRate - target) <= 0.1f }
            ?: sameResModes.minByOrNull { abs(it.refreshRate - target * 2f) }
                ?.takeIf { abs(it.refreshRate - target * 2f) <= 0.1f }
            ?: return

        if (best.modeId != current.modeId) {
            Log.i(TAG, "Switching refresh rate: ${current.refreshRate}Hz -> ${best.refreshRate}Hz")
            val attrs = window.attributes
            attrs.preferredDisplayModeId = best.modeId
            window.attributes = attrs
        }
    }

    fun restoreOriginalDisplayMode(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val modeId = originalModeId ?: return
        val window = activity.window ?: return
        val attrs = window.attributes
        attrs.preferredDisplayModeId = modeId
        window.attributes = attrs
        originalModeId = null
    }
}
