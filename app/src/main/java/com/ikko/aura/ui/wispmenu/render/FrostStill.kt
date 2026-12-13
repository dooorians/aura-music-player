package com.ikko.aura.ui.wispmenu.render

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import java.util.concurrent.Executors
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The frost of a menu panel, as BitChord makes it (see its IosMenu and SnapshotBackdrop): not the window live under the panel, but one still of it,
 * taken as the menu opens, a quarter of the window's size, its colours pushed up (saturation 1.8) and blurred wide (24 dp). Nothing is blurred again
 * while the panel grows or sits there: the panel is the still drawn through its shape, under a veil of its own colour. Taking it costs a copy of the
 * window at a quarter of its size and a blur of that, once, off the main thread.
 */
internal object FrostStillNative {
  val available: Boolean = runCatching { System.loadLibrary("aura_frost") }.isSuccess

  @JvmStatic
  external fun nativeFrostBitmap(
    src: Bitmap,
    dst: Bitmap,
    boxes: IntArray,
    saturation: Float,
  ): Boolean
}

internal object FrostStill {
  private const val Reduction = 4
  private const val Saturation = 1.8f
  private const val BlurDp = 24f
  private val main = Handler(Looper.getMainLooper())
  private val worker = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "WispMenu.frost").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }
  }

  /**
   * Whether menus and buttons are frosted (the default), as BitChord's are, or the lens of glass: `adb shell setprop debug.wisp.menu glass`, then a
   * restart, brings the glass back. Read once for the run.
   */
  val enabled: Boolean by lazy {
    runCatching {
      val properties = Class.forName("android.os.SystemProperties")
      properties.getMethod("get", String::class.java, String::class.java).invoke(null, "debug.wisp.menu", "frost") != "glass"
    }.getOrDefault(true)
  }

  /** How much of the panel's veil covers the still, as a fraction: 0.20 (BitChord's is 0.60, which was too dark here); `adb shell setprop debug.wisp.veil 35` (percent) to try another. */
  val veil: Float by lazy {
    runCatching {
      val properties = Class.forName("android.os.SystemProperties")
      (properties.getMethod("get", String::class.java, String::class.java).invoke(null, "debug.wisp.veil", "20") as String).toInt() / 100f
    }.getOrDefault(.20f)
  }

  /** Takes the still of [window] and hands it to [done] on the main thread (null when the window could not be copied). */
  fun capture(window: Window, density: Float, done: (Bitmap?) -> Unit) {
    val decor = window.decorView
    if (!decor.isAttachedToWindow || decor.width <= 0 || decor.height <= 0) {
      done(null)
      return
    }
    val width = max(decor.width / Reduction, 1)
    val height = max(decor.height / Reduction, 1)
    val copy = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
      PixelCopy.request(window, copy, { result ->
        if (result != PixelCopy.SUCCESS) {
          copy.recycle()
          done(null)
          return@request
        }
        worker.execute {
          val frost = runCatching { process(copy, density) }.getOrNull()
          // The copy is read once, into the frost: its pixels are given back now rather than at the next collection.
          copy.recycle()
          main.post { done(frost) }
        }
      }, main)
    } catch (_: Throwable) {
      done(null)
    }
  }

  /**
   * Produces a pop-up-menu-style frosted copy of [source]: boosts colour vibrancy by [saturation]
   * and runs a 3-pass separable Gaussian blur of radius [sigmaPx] (in pixels of [source]).
   */
  internal fun frostBitmap(source: Bitmap, sigmaPx: Float, saturation: Float = Saturation): Bitmap {
    val width = source.width
    val height = source.height
    val boxes = boxesForGauss(sigmaPx.coerceAtLeast(0.5f))
    if (FrostStillNative.available && source.config == Bitmap.Config.ARGB_8888) {
      val dst = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
      if (FrostStillNative.nativeFrostBitmap(source, dst, boxes, saturation)) {
        return dst
      }
      dst.recycle()
    }
    val pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    val red = IntArray(pixels.size)
    val green = IntArray(pixels.size)
    val blue = IntArray(pixels.size)
    for (i in pixels.indices) {
      val p = pixels[i]
      val r = Color.red(p)
      val g = Color.green(p)
      val b = Color.blue(p)
      val luminance = .213f * r + .715f * g + .072f * b
      red[i] = (luminance + (r - luminance) * saturation).roundToInt().coerceIn(0, 255)
      green[i] = (luminance + (g - luminance) * saturation).roundToInt().coerceIn(0, 255)
      blue[i] = (luminance + (b - luminance) * saturation).roundToInt().coerceIn(0, 255)
    }
    val scratch = IntArray(pixels.size)
    for (channel in arrayOf(red, green, blue)) {
      for (size in boxes) boxBlur(channel, scratch, width, height, (size - 1) / 2)
    }
    for (i in pixels.indices) pixels[i] = Color.rgb(red[i], green[i], blue[i])
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
  }

  private fun process(source: Bitmap, density: Float): Bitmap =
    frostBitmap(source, BlurDp * density / Reduction, Saturation)

  /** Three box widths whose passes make a gaussian of [sigma]. */
  private fun boxesForGauss(sigma: Float): IntArray {
    val passes = 3
    val ideal = sqrt(12f * sigma * sigma / passes + 1f)
    var lower = floor(ideal).toInt()
    if (lower % 2 == 0) lower--
    lower = max(lower, 1)
    val upper = lower + 2
    val middle = ((12f * sigma * sigma - passes * lower * lower - 4f * passes * lower - 3f * passes) / (-4f * lower - 4f)).roundToInt()
    return IntArray(passes) { if (it < middle) lower else upper }
  }

  /** One box blur of radius [r] (the edge's pixel repeated beyond the edge), across then down; the result is in [channel]. */
  internal fun boxBlur(channel: IntArray, scratch: IntArray, width: Int, height: Int, r: Int) {
    val span = 2 * r + 1
    for (y in 0 until height) {
      val row = y * width
      var sum = 0
      for (i in -r..r) sum += channel[row + min(max(i, 0), width - 1)]
      for (x in 0 until width) {
        scratch[row + x] = (sum + span / 2) / span
        sum += channel[row + min(x + r + 1, width - 1)] - channel[row + max(x - r, 0)]
      }
    }
    for (x in 0 until width) {
      var sum = 0
      for (i in -r..r) sum += scratch[min(max(i, 0), height - 1) * width + x]
      for (y in 0 until height) {
        channel[y * width + x] = (sum + span / 2) / span
        sum += scratch[min(y + r + 1, height - 1) * width + x] - scratch[max(y - r, 0) * width + x]
      }
    }
  }
}
