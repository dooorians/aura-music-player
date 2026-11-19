package com.ikko.aura.util

/**
 * A box blur of [radius] pixels on ARGB [pixels] ([width] by [height]), in place, [passes] times over (two or three passes of a box
 * look like a gaussian). Each row and each column is a running sum, so the cost is the number of pixels, not the radius. The edges
 * repeat their last pixel, so the picture does not darken towards them.
 *
 * Made for a small picture (the player's ground, a tenth of its size) that is then drawn up smoothly to the whole screen: that is a
 * blur of ten times the radius for a few milliseconds of work.
 */
fun boxBlur(pixels: IntArray, width: Int, height: Int, radius: Int, passes: Int = 2) {
    require(pixels.size == width * height) { "pixels does not match ${width}x$height" }
    if (radius < 1 || width < 1 || height < 1) return
    val line = IntArray(maxOf(width, height))
    repeat(passes) {
        for (y in 0 until height) blurLine(pixels, y * width, 1, width, radius, line)
        for (x in 0 until width) blurLine(pixels, x, width, height, radius, line)
    }
}

/** One row or column: [count] pixels from [start], [stride] apart. */
private fun blurLine(pixels: IntArray, start: Int, stride: Int, count: Int, radius: Int, line: IntArray) {
    val window = 2 * radius + 1
    var a = 0; var r = 0; var g = 0; var b = 0
    fun at(i: Int) = pixels[start + i.coerceIn(0, count - 1) * stride]
    for (i in -radius..radius) {
        val p = at(i)
        a += p ushr 24; r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
    }
    for (i in 0 until count) {
        line[i] = ((a / window) shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
        val out = at(i - radius)
        val into = at(i + radius + 1)
        a += (into ushr 24) - (out ushr 24)
        r += ((into shr 16) and 0xFF) - ((out shr 16) and 0xFF)
        g += ((into shr 8) and 0xFF) - ((out shr 8) and 0xFF)
        b += (into and 0xFF) - (out and 0xFF)
    }
    for (i in 0 until count) pixels[start + i * stride] = line[i]
}
