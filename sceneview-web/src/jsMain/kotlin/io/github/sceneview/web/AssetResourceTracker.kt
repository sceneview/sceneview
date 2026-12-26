package io.github.sceneview.web

/**
 * Owns one live handle per key: adopting a new one for a key destroys the previous one, and
 * teardown destroys them all, so nothing leaks on the GPU. Generic, so the bookkeeping is
 * testable without Filament.
 *
 * @param destroyer invoked with a handle that must be released on the GPU
 */
internal class AssetResourceTracker<T>(
    private val destroyer: (T) -> Unit,
) {

    private val byKey = mutableMapOf<Any, T>()

    /** The handle currently held for [key], or `null` if none. */
    fun current(key: Any): T? = byKey[key]

    /** Adopt [handle] for [key], destroying the handle it replaces first. */
    fun replaceWith(key: Any, handle: T) {
        byKey[key]?.let(destroyer)
        byKey[key] = handle
    }

    /** Release one owner's asset without affecting any other slot. Idempotent. */
    fun release(key: Any) {
        byKey.remove(key)?.let(destroyer)
    }

    /** Destroy every tracked handle. Idempotent. */
    fun release() {
        byKey.values.forEach(destroyer)
        byKey.clear()
    }
}
