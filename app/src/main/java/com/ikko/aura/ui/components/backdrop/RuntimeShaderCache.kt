/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 *
 * Vendored so the library ships as source with this app (binary AARs compiled
 * against older Compose broke at runtime) and to add a backdrop resolution
 * scale for cheaper effect rendering. KMP expect/actual declarations were
 * merged into this single Android source set. Package renamed accordingly.
 */
package com.ikko.aura.ui.components.backdrop

import org.intellij.lang.annotations.Language

sealed interface RuntimeShaderCache {

    fun obtainRuntimeShader(key: String, @Language("AGSL") string: String): RuntimeShader
}

internal class RuntimeShaderCacheImpl : RuntimeShaderCache {

    private class Held(val source: String, val shader: RuntimeShader)

    private val runtimeShaders = mutableMapOf<String, Held>()

    override fun obtainRuntimeShader(key: String, string: String): RuntimeShader {
        return runtimeShaders.getOrPut(key) { Held(string, RuntimeShaderPool.take(string)) }.shader
    }

    fun clear() {
        runtimeShaders.values.forEach { RuntimeShaderPool.giveBack(it.source, it.shader) }
        runtimeShaders.clear()
    }
}

/**
 * Vendored addition: the shaders of the surfaces that have gone, for the ones that come. Making one compiles its program (about 2 ms each), and every
 * glass button did it as it appeared: some 14 ms in the first frame of each page, for programs already compiled. One shader is only ever held by one
 * surface at a time, and each sets all of its values before it uses it; what was drawn with it keeps the values it was drawn with.
 */
internal object RuntimeShaderPool {
    private const val KEPT_OF_EACH = 16
    private val free = HashMap<String, ArrayDeque<RuntimeShader>>()

    fun take(source: String): RuntimeShader =
        synchronized(free) { free[source]?.removeLastOrNull() } ?: RuntimeShader(source)

    fun giveBack(source: String, shader: RuntimeShader) {
        synchronized(free) {
            val kept = free.getOrPut(source) { ArrayDeque() }
            if (kept.size < KEPT_OF_EACH) kept.addLast(shader)
        }
    }

    /** Has [count] of them ready, off the main thread: for the first page opened. */
    fun prepare(source: String, count: Int) = repeat(count) { giveBack(source, RuntimeShader(source)) }
}
