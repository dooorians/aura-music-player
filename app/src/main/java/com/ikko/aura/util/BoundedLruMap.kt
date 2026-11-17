package com.ikko.aura.util

/**
 * Thread-safe access-ordered LRU map bounded to [maxEntries].
 */
class BoundedLruMap<K, V>(private val maxEntries: Int) {
    private val map = object : LinkedHashMap<K, V>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > maxEntries
    }

    @Synchronized
    operator fun get(key: K): V? = map[key]

    @Synchronized
    operator fun set(key: K, value: V) {
        map[key] = value
    }

    @Synchronized
    fun putIfAbsent(key: K, value: V): V? {
        val existing = map[key]
        if (existing != null) return existing
        map[key] = value
        return null
    }

    @Synchronized
    fun remove(key: K): V? = map.remove(key)

    @Synchronized
    fun containsKey(key: K): Boolean = map.containsKey(key)

    @get:Synchronized
    val size: Int get() = map.size
}
