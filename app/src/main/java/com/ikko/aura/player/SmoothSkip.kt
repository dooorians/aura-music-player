package com.ikko.aura.player

import android.os.SystemClock
import androidx.media3.exoplayer.ExoPlayer
import com.ikko.aura.player.smart.AutomixSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The descent of the volume before a change of song. It was half of the smooth skip's length (a second, at two seconds): the title and the cover
 * of the next song came when it ended, so each press on "next" while music was playing was a wait. It is now just long enough that the volume does not
 * drop in a step (a click), and the change is made at once, the new song coming up from silence over the whole of the setting's half.
 */
internal object SkipFade {
    const val DOWN_MS = 60L

    fun descentMs(volume: Float): Long = (DOWN_MS * volume.coerceIn(0f, 1f)).toLong()
}

/**
 * The fade of a change of track, on the side of the service: the track that was playing goes down, the change is made at silence, and the new one comes
 * up, so a press on "next" is a transition and not a cut. A volume ramp on the player that is playing, not a blend of two tracks: the point of pressing
 * next is usually to stop hearing the current track, so it is not left under the new one (a natural end of a track is [CrossfadeController]'s).
 *
 * The new track comes up over half of [AutomixSettings.smoothSkipSeconds]; the one before goes down over [SkipFade.DOWN_MS] only (the change is made at once).
 *
 * Two kinds of change reach it. One from outside the app (the notification, a headset, a car) is faded here, down and up. One from the app itself has
 * already been faded down by [PlayerController] (the app's screens follow the controller's own idea of the state, which a delayed change here made swing
 * back and forth: the cover of the next track, then of the old one, then of the next one again): it arrives at silence, and only the way up is left to
 * do. Whoever else takes the volume while a ramp runs here (the app starting its own descent) is let have it: the ramp stops, and gives nothing back.
 * Nothing is faded while the music is paused, when a crossfade of the Automix is running (it owns the volume then), or when the setting is off.
 */
class SmoothSkip(
    private val scope: CoroutineScope,
    private val player: () -> ExoPlayer,
    /** True while [CrossfadeController] has the volume: this class neither starts nor goes on then. */
    private val crossfadeBusy: () -> Boolean,
) {
    private var job: Job? = null
    private var goingDown = false

    /** Set by a press that comes during the descent: it is finished at once. */
    private var hurry = false
    private val pending = ArrayList<() -> Unit>()

    /** What this class last gave the volume: a different value found later is somebody else's. */
    private var written = -1f

    private fun half() = AutomixSettings.smoothSkipSeconds.value.coerceAtLeast(1) * 500L

    /** Carries out [action] (the change of track itself), faded if it should be. */
    fun run(action: () -> Unit) {
        val p = player()
        val silent = p.volume < SILENT
        val faded = AutomixSettings.smoothSkipEnabled.value && !crossfadeBusy() && (p.isPlaying || goingDown || job?.isActive == true || silent)
        if (!faded) {
            abandon(p)
            action()
            return
        }
        pending += action
        if (goingDown) {
            hurry = true
            return
        }
        job?.cancel()
        goingDown = true
        hurry = false
        job = scope.launch {
            // From where the volume is (a fade coming up is turned round), over the share of the time that is left to it.
            val from = player().volume.coerceIn(0f, 1f)
            if (!ramp(from, 0f, SkipFade.descentMs(from), canHurry = true)) { give(); return@launch }
            val actions = pending.toList()
            pending.clear()
            goingDown = false
            hurry = false
            set(0f)
            actions.forEach { it() }
            if (ramp(0f, 1f, half())) finish() else give()
        }
    }

    /**
     * A change that does not pass through [run] (a new queue) made while the app has taken the volume down: the way up is done here, from silence.
     * A volume that is not down is left alone.
     */
    fun riseFromSilence() {
        val p = player()
        val v = p.volume
        // Only rise if the volume was pulled down (under 0.25f). Un-faded changes or app startup leave volume at ~1f.
        if (!AutomixSettings.smoothSkipEnabled.value || crossfadeBusy() || v >= 0.25f) return
        job?.cancel()
        goingDown = false
        pending.clear()
        job = scope.launch {
            val ms = (half() * (1f - v)).toLong().coerceAtLeast(50L)
            if (ramp(v, 1f, ms)) finish() else give()
        }
    }

    private fun set(v: Float) {
        written = v
        player().volume = v
    }

    /** True if the ramp got to its end; false if the crossfade or somebody else took the volume. */
    private suspend fun ramp(from: Float, to: Float, ms: Long, canHurry: Boolean = false): Boolean {
        if (ms <= 0L) { set(to); return true }
        var start = SystemClock.elapsedRealtime()
        var from = from
        var ms = ms
        var hurried = false
        written = from
        while (true) {
            if (crossfadeBusy()) return false
            // The volume is not what this class left it at: the app is taking it down for a change of its own.
            if (abs(player().volume - written) > TAKEN) return false
            if (canHurry && hurry && !hurried) {
                // From where it is, to nothing, in a tenth of a second at most.
                hurried = true
                from = player().volume
                ms = (HURRY_MS * from).toLong().coerceAtLeast(1L)
                start = SystemClock.elapsedRealtime()
            }
            val t = ((SystemClock.elapsedRealtime() - start).toFloat() / ms).coerceIn(0f, 1f)
            // A cosine curve: it leaves and arrives gently, so neither end of the fade is heard as a step.
            val eased = (1f - cos(PI.toFloat() * t)) / 2f
            set(from + (to - from) * eased)
            if (t >= 1f) return true
            delay(FRAME_MS)
        }
    }

    private fun finish() {
        goingDown = false
        job = null
        if (!crossfadeBusy()) set(1f)
    }

    /** The ramp stopped for somebody else: nothing is given back, and what was waiting for it is not carried out here. */
    private fun give() {
        goingDown = false
        hurry = false
        pending.clear()
        job = null
        // Watchdog: If nobody (crossfade or descent) actually has the volume, don't leave the player muted.
        scope.launch {
            delay(AutomixSettings.smoothSkipSeconds.value.coerceAtLeast(1) * 500L + 250L)
            if (job == null && !goingDown && !crossfadeBusy()) {
                val p = player()
                if (p.volume < SILENT && p.isPlaying) {
                    set(1f)
                }
            }
        }
    }

    /** A change made with no fade while one was running: it ends where it is, the volume given back. */
    private fun abandon(p: ExoPlayer) {
        if (job?.isActive == true) {
            job?.cancel()
            pending.clear()
            goingDown = false
            hurry = false
            if (!crossfadeBusy()) p.volume = 1f
        }
        job = null
    }

    private companion object {
        const val FRAME_MS = 16L
        const val HURRY_MS = 100L
        const val SILENT = 0.02f
        const val TAKEN = 0.08f
    }
}
