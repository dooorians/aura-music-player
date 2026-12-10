package com.ikko.aura.ui.screens.nowplaying

/** Une étape du flou du fond en natif (frost_jni.cpp) : les mêmes calculs que GroundFrost, plusieurs fois plus vite. */
internal object GroundFrostNative {
    /** Faux là où la bibliothèque ne se charge pas (les tests sur l'ordinateur) : la version Kotlin sert alors. */
    val available: Boolean = runCatching { System.loadLibrary("aura_frost") }.isSuccess

    @JvmStatic
    external fun stage(
        cur: IntArray, prev: IntArray, scratch: IntArray, sums: IntArray, out: IntArray,
        sw: Int, sh: Int, radius: Int, passCount: Int, from: Int, exact: Int, stage: Int, stages: Int,
        rowDepth: FloatArray, rowSat: FloatArray,
    )
}
