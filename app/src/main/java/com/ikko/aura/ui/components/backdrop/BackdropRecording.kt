package com.ikko.aura.ui.components.backdrop

import androidx.compose.ui.unit.IntSize

/**
 * When a glass surface has to record again the picture of what is behind it.
 *
 * A surface recorded it every time it was drawn, and it is drawn whenever its own content changes (a progress bar, a title that scrolls): about 25
 * times a second for the mini player over a page that had not moved. Each recording makes the layer with the blur and the lens render again, two or
 * three passes of the GPU, for a picture that is the very same. It is recorded again now only when something it depends on has changed.
 */
internal object BackdropRecording {
    /** A backdrop that cannot say whether it has changed: it is recorded every time, as it always was. */
    const val UNKNOWN = -1

    fun needsRecord(
        hasRecorded: Boolean,
        version: Int,
        lastVersion: Int,
        recordSize: IntSize,
        lastRecordSize: IntSize,
        dirty: Boolean,
        alwaysRecord: Boolean,
    ): Boolean =
        !hasRecorded || alwaysRecord || dirty || version == UNKNOWN || version != lastVersion || recordSize != lastRecordSize

    /** The version of backdrops drawn one over the other: another when any of them is, unknown when any cannot say. */
    fun combine(vararg versions: Int): Int {
        var sum = 0
        for (v in versions) {
            if (v == UNKNOWN) return UNKNOWN
            sum += v
        }
        return sum
    }
}
