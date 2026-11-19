package com.ikko.aura.util

import java.util.concurrent.ConcurrentHashMap

/**
 * What a pure function made of a key, kept for the next time it is asked. Emptied whole when it reaches [max] entries, so it never grows
 * without end; what is asked again is worked out again, and is the same.
 */
class BoundedCache<K : Any, V : Any>(private val max: Int) {
    private val map = ConcurrentHashMap<K, V>()

    val size: Int get() = map.size

    fun getOrPut(key: K, compute: (K) -> V): V {
        map[key]?.let { return it }
        val value = compute(key)
        if (map.size >= max) map.clear()
        map[key] = value
        return value
    }
}
