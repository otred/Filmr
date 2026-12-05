package com.filmr.tv.core.player

import android.app.Activity
import android.os.Build
import android.view.Display
import kotlin.math.roundToInt

object DisplayCapabilities {
    data class Snapshot(
        val supportsFrameRateSwitching: Boolean,
        val supportsResolutionSwitching: Boolean,
        val supportedModes: List<Display.Mode>,
        val currentModeId: Int
    )

    fun detect(activity: Activity): Snapshot? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
        val display = activity.window?.decorView?.display ?: return null
        val modes = display.supportedModes.toList()
        val current = display.mode
        val sameResModes = modes.filter {
            it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
        }
        val distinctRates = sameResModes.map { (it.refreshRate * 1000f).roundToInt() }.toSet()
        val distinctRes = modes.map { it.physicalWidth to it.physicalHeight }.toSet()
        return Snapshot(
            supportsFrameRateSwitching = distinctRates.size >= 2,
            supportsResolutionSwitching = distinctRes.size >= 2,
            supportedModes = modes,
            currentModeId = current.modeId
        )
    }
}
