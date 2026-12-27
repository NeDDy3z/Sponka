package com.neddy.nnotes.platform

/** android.util.LruCache on Android: a thread-safe cache holding up to maxSize units of [sizeOf]. */
expect open class LruCache<K : Any, V : Any>(maxSize: Int) {
    protected open fun sizeOf(key: K, value: V): Int
    protected open fun entryRemoved(evicted: Boolean, key: K, oldValue: V, newValue: V?)
    fun get(key: K): V?
    fun put(key: K, value: V): V?
    fun remove(key: K): V?
    fun evictAll()
    fun size(): Int
    fun maxSize(): Int
    fun snapshot(): MutableMap<K, V>
    open fun resize(maxSize: Int)
    open fun trimToSize(maxSize: Int)
    final override fun toString(): String
}
