package com.ikko.aura.ui.screens.nowplaying

/**
 * Le flou progressif du fond du lecteur (6 étapes, de plus en plus large vers le bas), au tiers de la taille de l'écran.
 *
 * Même résultat, au pixel près, que le calcul d'origine (voir GroundFrostTest), pour bien moins de travail :
 * - une étape ne sert qu'aux lignes où elle est montrée (la 6e, au dernier septième de l'écran) et à la suivante : elle n'est faite que
 *   sur ces lignes, plus la portée de ses passes au-dessus (là où le bord de la zone fausse le flou, rien n'est lu) ;
 * - le flou en boîte traite rouge, vert et bleu dans la même passe, rangés côte à côte, en parcourant la mémoire dans l'ordre
 *   (mêmes sommes entières, canal par canal).
 */
internal object GroundFrost {

    /**
     * [srcPixels] ([sw] x [sh]) flouté étape par étape : la ligne `sy` montre l'étape de [rowDepth] (0 à 6, entre deux étapes un mélange),
     * saturée de [rowSat]. [radii] et [passes] : le rayon et le nombre de passes de chaque étape. [checkpoint] est appelé entre les étapes.
     */
    fun progressive(
        srcPixels: IntArray,
        sw: Int,
        sh: Int,
        rowDepth: FloatArray,
        rowSat: FloatArray,
        radii: IntArray,
        passes: IntArray,
        checkpoint: () -> Unit = {},
        /** Les étapes en natif (frost_jni.cpp, mêmes pixels) quand la bibliothèque est là. */
        native: Boolean = GroundFrostNative.available,
    ): IntArray {
        val n = sw * sh
        val stages = radii.size
        // Rouge, vert et bleu côte à côte (r, g, b, r, g, b...) : une passe de flou les traite ensemble, en lisant la mémoire dans l'ordre.
        val cur = IntArray(3 * n)
        val prev = IntArray(3 * n)
        val scratch = IntArray(3 * n)
        val sums = IntArray(3 * sw)
        for (i in 0 until n) {
            val p = srcPixels[i]
            val k = 3 * i
            cur[k] = (p ushr 16) and 0xFF
            cur[k + 1] = (p ushr 8) and 0xFF
            cur[k + 2] = p and 0xFF
        }
        // La première ligne dont chaque étape doit être juste (montrée, ou lue par la suivante).
        val exactFrom = exactRows(rowDepth, radii, passes)
        val outPixels = IntArray(n)
        for (stage in 1..stages) {
            checkpoint()
            val exact = exactFrom[stage - 1]
            if (exact >= sh) continue
            // Au-dessus de `exact`, la portée des passes : le bord de la zone y fausse le flou, qui n'atteint pas `exact`.
            val from = (exact - reach(radii[stage - 1], passes[stage - 1])).coerceAtLeast(0)
            if (native) {
                GroundFrostNative.stage(
                    cur, prev, scratch, sums, outPixels, sw, sh, radii[stage - 1], passes[stage - 1], from, exact, stage, stages, rowDepth, rowSat,
                )
                continue
            }
            if (stage > 1) {
                val at = 3 * exact * sw
                System.arraycopy(cur, at, prev, at, 3 * n - at)
            }
            val r = radii[stage - 1]
            repeat(passes[stage - 1]) { boxBlurRgbRows(cur, scratch, sums, sw, sh, r, from) }
            val lowerBound = (stage - 1).toFloat()
            for (sy in exact until sh) {
                if (!shows(stage, stages, rowDepth[sy])) continue
                val sat = rowSat[sy]
                val rowOff = sy * sw
                if (stage == 1) {
                    for (x in 0 until sw) {
                        val idx = rowOff + x
                        val k = 3 * idx
                        val rf = cur[k].toFloat()
                        val gf = cur[k + 1].toFloat()
                        val bf = cur[k + 2].toFloat()
                        val lum = 0.213f * rf + 0.715f * gf + 0.072f * bf
                        val rr = (lum + (rf - lum) * sat).toInt().coerceIn(0, 255)
                        val gg = (lum + (gf - lum) * sat).toInt().coerceIn(0, 255)
                        val bb = (lum + (bf - lum) * sat).toInt().coerceIn(0, 255)
                        outPixels[idx] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
                    }
                } else {
                    val f = (rowDepth[sy] - lowerBound).coerceIn(0f, 1f)
                    val inv = 1f - f
                    for (x in 0 until sw) {
                        val idx = rowOff + x
                        val k = 3 * idx
                        val rf = prev[k] * inv + cur[k] * f
                        val gf = prev[k + 1] * inv + cur[k + 1] * f
                        val bf = prev[k + 2] * inv + cur[k + 2] * f
                        val lum = 0.213f * rf + 0.715f * gf + 0.072f * bf
                        val rr = (lum + (rf - lum) * sat).toInt().coerceIn(0, 255)
                        val gg = (lum + (gf - lum) * sat).toInt().coerceIn(0, 255)
                        val bb = (lum + (bf - lum) * sat).toInt().coerceIn(0, 255)
                        outPixels[idx] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
                    }
                }
            }
        }
        return outPixels
    }

    /** Whether the row of depth [d] shows [stage] (of [stages]): the same bands as the original. */
    private fun shows(stage: Int, stages: Int, d: Float): Boolean = when (stage) {
        1 -> d <= 1f
        stages -> d > (stage - 1).toFloat()
        else -> d > (stage - 1).toFloat() && d <= stage.toFloat()
    }

    /** How far up a stage's passes carry an edge: one radius a pass. */
    private fun reach(radius: Int, passCount: Int): Int = radius * passCount

    /**
     * For each stage, the first row from which its result must be exact: the rows it shows, and those the next stage reads (its own rows,
     * and its passes' reach above them). Rows above are not computed. sh (or more) when nothing of the stage is ever read.
     */
    internal fun exactRows(rowDepth: FloatArray, radii: IntArray, passes: IntArray): IntArray {
        val stages = radii.size
        val sh = rowDepth.size
        val firstShown = IntArray(stages) { s -> (0 until sh).firstOrNull { shows(s + 1, stages, rowDepth[it]) } ?: Int.MAX_VALUE }
        val exact = IntArray(stages)
        for (s in stages - 1 downTo 0) {
            val next = if (s + 1 < stages && exact[s + 1] < Int.MAX_VALUE) exact[s + 1] - reach(radii[s + 1], passes[s + 1]) else Int.MAX_VALUE
            exact[s] = minOf(firstShown[s], next).coerceAtLeast(0)
        }
        return exact
    }

    /**
     * One box blur of radius [r] of the rows from [from] down ([from] taken as the top edge, its row repeated above it, as row 0 was),
     * across then down, of the three channels side by side in [rgb] (r, g, b per pixel); the result is in [rgb]. The same integer sums
     * per channel as FrostStill.boxBlur, so the same values.
     */
    internal fun boxBlurRgbRows(rgb: IntArray, scratch: IntArray, sums: IntArray, width: Int, height: Int, r: Int, from: Int) {
        val span = 2 * r + 1
        val half = span / 2
        val lastX = width - 1
        for (y in from until height) {
            val row = 3 * y * width
            var sr = 0
            var sg = 0
            var sb = 0
            for (i in -r..r) {
                val k = row + 3 * (if (i < 0) 0 else if (i > lastX) lastX else i)
                sr += rgb[k]; sg += rgb[k + 1]; sb += rgb[k + 2]
            }
            var x = 0
            while (x < width) {
                val o = row + 3 * x
                scratch[o] = (sr + half) / span
                scratch[o + 1] = (sg + half) / span
                scratch[o + 2] = (sb + half) / span
                val add = x + r + 1
                val sub = x - r
                val a = row + 3 * (if (add > lastX) lastX else add)
                val d = row + 3 * (if (sub < 0) 0 else sub)
                sr += rgb[a] - rgb[d]
                sg += rgb[a + 1] - rgb[d + 1]
                sb += rgb[a + 2] - rgb[d + 2]
                x++
            }
        }
        val lastY = height - 1
        val rowLen = 3 * width
        java.util.Arrays.fill(sums, 0, rowLen, 0)
        for (i in -r..r) {
            val yy = from + i
            val src = (if (yy < from) from else if (yy > lastY) lastY else yy) * rowLen
            for (c in 0 until rowLen) sums[c] += scratch[src + c]
        }
        for (y in from until height) {
            val row = y * rowLen
            for (c in 0 until rowLen) rgb[row + c] = (sums[c] + half) / span
            val addRow = (if (y + r + 1 > lastY) lastY else y + r + 1) * rowLen
            val subRow = (if (y - r < from) from else y - r) * rowLen
            for (c in 0 until rowLen) sums[c] += scratch[addRow + c] - scratch[subRow + c]
        }
    }
}
