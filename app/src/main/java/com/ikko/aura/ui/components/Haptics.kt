package com.ikko.aura.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * What the finger did, for its vibration: each kind of action has a feel of its own, so the hand knows what happened without looking
 * (a song changing is not a pause, a pause is not a tap). Android's own feedback, so the system's haptics setting is respected and no
 * permission is needed.
 */
enum class Haptic {
    /** A plain button: a light key tap. */
    Tap,

    /** The song changes (next, previous, a swipe across the player or the mini player): a firm click. */
    Skip,

    /** Playback starts: the "on" of a switch, rising. */
    Play,

    /** Playback stops: the "off" of a switch, falling. */
    Pause,

    /** Something is switched on (shuffle, repeat, a setting). */
    ToggleOn,

    /** Something is switched off. */
    ToggleOff,

    /** Something is kept (a favourite added, a song added to a playlist). */
    Confirm,

    /** The finger first takes the seek bar. */
    SeekStart,

    /** The finger lets the seek bar go. */
    SeekEnd,

    /** A small step along a drag (a band of the equaliser, a letter of the index). */
    Tick,

    /** A swipe goes far enough to act (the player closing, a page going back). */
    Threshold,

    /** A long press that opens a menu. */
    LongPress,

    /** Another tab, another segment. */
    Segment,
}

object WispHaptics {
    /** The Android feedback constant for [haptic] on an [sdk]: the richer ones from 34 (Android 14) and 30, simple ones before. */
    fun constantFor(haptic: Haptic, sdk: Int): Int = when (haptic) {
        Haptic.Tap -> HapticFeedbackConstants.KEYBOARD_TAP
        Haptic.Skip -> HapticFeedbackConstants.CONTEXT_CLICK
        Haptic.Play -> when {
            sdk >= 34 -> HapticFeedbackConstants.TOGGLE_ON
            sdk >= 30 -> HapticFeedbackConstants.CONFIRM
            else -> HapticFeedbackConstants.VIRTUAL_KEY
        }
        Haptic.Pause -> when {
            sdk >= 34 -> HapticFeedbackConstants.TOGGLE_OFF
            sdk >= 30 -> HapticFeedbackConstants.GESTURE_END
            else -> HapticFeedbackConstants.KEYBOARD_TAP
        }
        Haptic.ToggleOn -> if (sdk >= 34) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.CONTEXT_CLICK
        Haptic.ToggleOff -> if (sdk >= 34) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.KEYBOARD_TAP
        Haptic.Confirm -> if (sdk >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.SeekStart -> when {
            sdk >= 34 -> HapticFeedbackConstants.DRAG_START
            sdk >= 30 -> HapticFeedbackConstants.GESTURE_START
            else -> HapticFeedbackConstants.VIRTUAL_KEY
        }
        Haptic.SeekEnd -> if (sdk >= 30) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.KEYBOARD_TAP
        Haptic.Tick -> if (sdk >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK
        Haptic.Threshold -> if (sdk >= 34) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.CONTEXT_CLICK
        Haptic.LongPress -> HapticFeedbackConstants.LONG_PRESS
        Haptic.Segment -> if (sdk >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
    }
}

/** Plays [haptic] on this view. */
fun View.haptic(haptic: Haptic) {
    performHapticFeedback(WispHaptics.constantFor(haptic, Build.VERSION.SDK_INT))
}

/** The app's vibrations, played on the window's view. */
@Stable
class Haptics internal constructor(private val view: View) {
    fun perform(haptic: Haptic) = view.haptic(haptic)
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view) }
}
