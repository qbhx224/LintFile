// LintFile â€?directory creation deduplication cache.
package io.github.qbhx224.lintfile.io.batch

import io.github.qbhx224.lintfile.io.path.stripHiddenChar

internal object DirDeduper {
    private const val MAX_ENTRIES = 4096
    private const val STRIPE_COUNT = 32

    private val created = object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>): Boolean =
            size > MAX_ENTRIES
    }
    private val mapLock = Any()
    private val stripes = Array(STRIPE_COUNT) { Any() }

    private fun stripeFor(key: String): Any =
        stripes[(key.hashCode() and 0x7FFFFFFF) % STRIPE_COUNT]

    fun ensure(path: String, create: () -> Boolean): Boolean {
        val key = path.stripHiddenChar()
        synchronized(mapLock) {
            if (created[key] == true) return true
        }
        synchronized(stripeFor(key)) {
            synchronized(mapLock) {
                if (created[key] == true) return true
            }
            val ok = try {
                create()
            } catch (e: Exception) {
                false
            }
            if (ok) {
                synchronized(mapLock) { created[key] = true }
            }
            return ok
        }
    }

    fun isCached(path: String): Boolean {
        val key = path.stripHiddenChar()
        synchronized(mapLock) { return created[key] == true }
    }

    fun invalidate(path: String) {
        val key = path.stripHiddenChar()
        synchronized(mapLock) { created.remove(key) }
    }

    fun invalidateAll() {
        synchronized(mapLock) { created.clear() }
    }
}
