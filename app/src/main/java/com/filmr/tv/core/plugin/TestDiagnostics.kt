package com.filmr.tv.core.plugin

import android.util.Log

data class TestDiagnostics(
    val steps: MutableList<String> = mutableListOf()
) {
    fun addStep(step: String) {
        steps.add(step)
        Log.d("PluginDiagnostics", step)
    }
}
