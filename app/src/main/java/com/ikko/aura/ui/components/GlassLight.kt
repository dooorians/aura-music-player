package com.ikko.aura.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Where the light on the glass comes from, as an angle from the top of the screen (radians, positive towards the right): it stays on the side of the
 * real sky as the phone is tilted, as Apple's Liquid Glass has its highlights glide along the edge. Pure, so it is tested without a phone.
 */
internal object TiltLight {
    /** The furthest the light goes from the top, either way: 35°. */
    const val MAX_ANGLE = 0.6109f

    /** How upright the phone has to be before the light follows: lying flat it stays at the top, whatever the sensor's noise. */
    private const val UPRIGHT_FROM = 0.12f
    private const val SMOOTHING_MS = 120f
    private const val STEP = (PI / 180.0).toFloat()
    private const val HOLD = STEP * .75f

    /**
     * The angle the light goes to for the sky's direction [gx], [gy], [gz] in the phone's frame (the gravity sensor: x to the right of the screen,
     * y to its top, z out of it). Scaled by how upright the phone is, so a phone lying flat has its light at the top.
     */
    fun target(gx: Float, gy: Float, gz: Float): Float {
        val g = kotlin.math.sqrt(gx * gx + gy * gy + gz * gz)
        if (g < 0.1f) return 0f
        val upright = ((hypot(gx, gy) / g - UPRIGHT_FROM) / (1f - UPRIGHT_FROM)).coerceIn(0f, 1f)
        // abs(gy): with the top below the horizon the sky is still on the side x says; atan2 of a negative y would swing between +π and -π.
        val roll = atan2(gx, kotlin.math.abs(gy))
        return (roll * upright).coerceIn(-MAX_ANGLE, MAX_ANGLE)
    }

    /** One step of the light towards [target] after [dtMs]: it follows the tilt over about a tenth of a second, without jumps. */
    fun smooth(previous: Float, target: Float, dtMs: Long): Float {
        val k = 1f - exp(-dtMs.coerceAtLeast(0L) / SMOOTHING_MS)
        return previous + (target - previous) * k
    }

    /** To the degree: the glass is built again only when the light moves by one. */
    fun rounded(angle: Float): Float = (angle / STEP).roundToInt() * STEP

    /**
     * The degree shown for the [smoothed] light when [current] is shown: kept until the light is three quarters of a degree past it, so a hand
     * that holds the phone about a half degree does not build the glass again at every sensor event.
     */
    fun shown(current: Float, smoothed: Float): Float =
        if (kotlin.math.abs(smoothed - current) > HOLD) rounded(smoothed) else current
}

/** The light all the glass of the app shares (see [TiltLight]). Read where the glass is drawn: a change redraws it, nothing is composed again. */
@Stable
class GlassLight {
    var angle by mutableFloatStateOf(0f)
        internal set
}

val LocalGlassLight = staticCompositionLocalOf { GlassLight() }

/**
 * The app's [GlassLight], following the gravity sensor while the app is in front. Not in the system's battery saver, nor with the animations turned
 * off in Android: the light then stays at the top and the sensor is not listened to.
 */
@Composable
fun rememberGlassLight(): GlassLight {
    val light = remember { GlassLight() }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(context, lifecycle) {
        val sensors = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val gravity = sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        var smoothed = 0f
        var lastAt = 0L
        var lastWritten = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val now = SystemClock.uptimeMillis()
                val target = TiltLight.target(event.values[0], event.values[1], event.values[2])
                smoothed = if (lastAt == 0L) target else TiltLight.smooth(smoothed, target, now - lastAt)
                lastAt = now
                val shown = TiltLight.shown(light.angle, smoothed)
                // Pause tilt-light shader re-bakes while the user is actively tapping/swiping so hand vibration
                // during taps or rapid track skips never forces all 6 glass surfaces to re-bake mid-animation.
                val touching = now - AuroraPace.lastTouchAt < 500L
                // At most about 30 times a second, and only when it has moved by a degree.
                if (!touching && shown != light.angle && now - lastWritten >= WRITE_EVERY_MS) {
                    light.angle = shown
                    lastWritten = now
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        var listening = false
        fun allowed(): Boolean =
            gravity != null && power?.isPowerSaveMode != true &&
                Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
        fun start() {
            if (listening || !allowed()) return
            lastAt = 0L
            listening = sensors!!.registerListener(listener, gravity, SensorManager.SENSOR_DELAY_GAME)
        }
        fun stop() {
            if (!listening) return
            sensors?.unregisterListener(listener)
            listening = false
            light.angle = 0f
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> start()
                Lifecycle.Event.ON_PAUSE -> stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) start()
        onDispose {
            lifecycle.removeObserver(observer)
            stop()
        }
    }
    return light
}

private const val WRITE_EVERY_MS = 33L
