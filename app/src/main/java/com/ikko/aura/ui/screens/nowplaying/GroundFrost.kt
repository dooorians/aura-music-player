package com.ikko.aura.ui.screens.nowplaying

/**
 * Le flou progressif du fond du lecteur (6 étapes, de plus en plus large vers le bas), au tiers de la taille de l'écran.
 *
 * Même résultat, au pixel près, que le calcul d'origine (voir GroundFrostTest), pour bien moins de travail :
 * - une étape ne sert qu'aux lignes où elle est montrée (la 6e, au dernier septième de l'écran) et à la suivante : elle n'est faite que
 *   sur ces lignes, plus la portée de ses passes au-dessus (là où le bord de la zone fausse le flou, rien n'est lu) ;
 * - le flou en boîte ne teste plus les bords au milieu de l'image et parcourt la mémoire dans l'ordre (mêmes sommes entières).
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
    ): IntArray {
        val n = sw * sh
        val stages = radii.size
        val curR = IntArray(n)
        val curG = IntArray(n)
        val curB = IntArray(n)
        val prevR = IntArray(n)
        val prevG = IntArray(n)
        val prevB = IntArray(n)
        val scratch = IntArray(n)
        val sums = IntArray(sw)
        for (i in 0 until n) {
            val p = srcPixels[i]
            curR[i] = (p ushr 16) and 0xFF
            curG[i] = (p ushr 8) and 0xFF
            curB[i] = p and 0xFF
        }
        // La première ligne montrée par chaque étape, puis la première dont chaque étape doit être juste (montrée, ou lue par la suivante).
        val exactFrom = exactRows(rowDepth, radii, passes)
        val outPixels = IntArray(n)
        for (stage in 1..stages) {
            checkpoint()
            val exact = exactFrom[stage - 1]
            if (exact >= sh) continue
            // Au-dessus de `exact`, la portée des passes : le bord de la zone y fausse le flou, qui n'atteint pas `exact`.
            val from = (exact - reach(radii[stage - 1], passes[stage - 1])).coerceAtLeast(0)
            if (stage > 1) {
                val at = exact * sw
                System.arraycopy(curR, at, prevR, at, n - at)
                System.arraycopy(curG, at, prevG, at, n - at)
                System.arraycopy(curB, at, prevB, at, n - at)
            }
            val r = radii[stage - 1]
            repeat(passes[stage - 1]) {
                boxBlurRows(curR, scratch, sums, sw, sh, r, from)
                boxBlurRows(curG, scratch, sums, sw, sh, r, from)
                boxBlurRows(curB, scratch, sums, sw, sh, r, from)
            }
            val lowerBound = (stage - 1).toFloat()
            for (sy in exact until sh) {
                if (!shows(stage, stages, rowDepth[sy])) continue
                val sat = rowSat[sy]
                val rowOff = sy * sw
                if (stage == 1) {
                    for (x in 0 until sw) {
                        val idx = rowOff + x
                        val rf = curR[idx].toFloat()
                        val gf = curG[idx].toFloat()
                        val bf = curB[idx].toFloat()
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
                        val rf = prevR[idx] * inv + curR[idx] * f
                        val gf = prevG[idx] * inv + curG[idx] * f
                        val bf = prevB[idx] * inv + curB[idx] * f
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
     * across then down; the result is in [channel]. The same integer sums as FrostStill.boxBlur, so the same values.
     */
    internal fun boxBlurRows(channel: IntArray, scratch: IntArray, sums: IntArray, width: Int, height: Int, r: Int, from: Int) {
        val span = 2 * r + 1
        val half = span / 2
        val lastX = width - 1
        for (y in from until height) {
            val row = y * width
            var sum = 0
            for (i in -r..r) sum += channel[row + (if (i < 0) 0 else if (i > lastX) lastX else i)]
            var x = 0
            // Left edge: the pixel leaving is clamped to the first.
            while (x < width && x - r < 0) {
                scratch[row + x] = (sum + half) / span
                val add = x + r + 1
                sum += channel[row + (if (add > lastX) lastX else add)] - channel[row]
                x++
            }
            // Middle: no clamp.
            val midEnd = width - r - 1
            while (x < midEnd) {
                scratch[row + x] = (sum + half) / span
                sum += channel[row + x + r + 1] - channel[row + x - r]
                x++
            }
            // Right edge: the pixel coming in is clamped to the last.
            while (x < width) {
                scratch[row + x] = (sum + half) / span
                val add = x + r + 1
                sum += channel[row + (if (add > lastX) lastX else add)] - channel[row + x - r]
                x++
            }
        }
        val lastY = height - 1
        java.util.Arrays.fill(sums, 0)
        for (i in -r..r) {
            val yy = from + i
            val src = (if (yy < from) from else if (yy > lastY) lastY else yy) * width
            for (x in 0 until width) sums[x] += scratch[src + x]
        }
        for (y in from until height) {
            val row = y * width
            for (x in 0 until width) channel[row + x] = (sums[x] + half) / span
            val addRow = (if (y + r + 1 > lastY) lastY else y + r + 1) * width
            val subRow = (if (y - r < from) from else y - r) * width
            for (x in 0 until width) sums[x] += scratch[addRow + x] - scratch[subRow + x]
        }
    }
}
