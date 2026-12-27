package com.neddy.nnotes.platform

actual open class LruCache<K : Any, V : Any> actual constructor(private var maxSize: Int) {
    private val map = LinkedHashMap<K, V>(0, 0.75f, true)
    private var size = 0

    protected actual open fun sizeOf(key: K, value: V): Int = 1

    protected actual open fun entryRemoved(evicted: Boolean, key: K, oldValue: V, newValue: V?) {}

    actual fun get(key: K): V? = synchronized(this) { map[key] }

    actual fun put(key: K, value: V): V? {
        val previous = synchronized(this) {
            size += sizeOf(key, value)
            map.put(key, value)?.also { size -= sizeOf(key, it) }
        }
        if (previous != null) entryRemoved(false, key, previous, value)
        trimToSize(maxSize)
        return previous
    }

    actual fun remove(key: K): V? {
        val previous = synchronized(this) { map.remove(key)?.also { size -= sizeOf(key, it) } }
        if (previous != null) entryRemoved(false, key, previous, null)
        return previous
    }

    actual fun evictAll() = trimToSize(-1)

    actual final override fun toString(): String = synchronized(this) { "LruCache[maxSize=$maxSize]" }

    actual fun size(): Int = synchronized(this) { size }

    actual fun maxSize(): Int = synchronized(this) { maxSize }

    actual fun snapshot(): MutableMap<K, V> = synchronized(this) { LinkedHashMap(map) }

    actual open fun resize(maxSize: Int) {
        synchronized(this) { this.maxSize = maxSize }
        trimToSize(maxSize)
    }

    actual open fun trimToSize(maxSize: Int) {
        while (true) {
            val eldest = synchronized(this) {
                if (size <= maxSize || map.isEmpty()) return
                val e = map.entries.first()
                map.remove(e.key)
                size -= sizeOf(e.key, e.value)
                e
            }
            entryRemoved(true, eldest.key, eldest.value, null)
        }
    }
}
