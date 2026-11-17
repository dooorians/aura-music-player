package com.ikko.aura.util

import java.util.concurrent.CopyOnWriteArrayList

/**
 * One place for the app's in-memory caches to hear [android.app.Application.onTrimMemory] without Android types in the
 * caches' own tests.
 */
object MemoryTrim {
    private class Entry(val onHidden: () -> Unit, val onPressure: () -> Unit)
    private val entries = CopyOnWriteArrayList<Entry>()

    fun register(onHidden: () -> Unit = {}, onPressure: () -> Unit = {}) {
        entries += Entry(onHidden, onPressure)
    }

    /** `20` = `TRIM_MEMORY_UI_HIDDEN`; `10`/`15`/`40+` = running low or in the background LRU list. */
    fun dispatch(level: Int) {
        when {
            level == 20 -> entries.forEach { it.onHidden() }
            level == 10 || level == 15 || level >= 40 -> entries.forEach { it.onPressure() }
        }
    }
}
