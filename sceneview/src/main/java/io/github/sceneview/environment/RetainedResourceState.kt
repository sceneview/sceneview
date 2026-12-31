package io.github.sceneview.environment

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import io.github.sceneview.AssetLoadState
import kotlinx.coroutines.isActive

/**
 * Main-thread-confined state for an asynchronously replaced resource.
 *
 * A request never clears [value]. Its result becomes visible only when [complete] receives a
 * non-null resource for the latest request. Results from superseded requests are released. A
 * successfully replaced value is retired until [releaseRetired] confirms that consumers have had
 * time to apply the new one.
 */
internal class RetainedResourceState<T>(private val release: (T) -> Unit) {
    private var requestId = 0L
    // Key the release effect by the swap itself. Distinct resources can compare equal.
    class Retirement<T>(val resource: T)
    var retired by mutableStateOf<Retirement<T>?>(null)
        private set

    /** By identity: two empty `Environment`s are equal, yet each one has to be released. */
    var value: T? by mutableStateOf(null, referentialEqualityPolicy())
        private set

    fun beginRequest(): Long = ++requestId

    /** Returns true only when [resource] became the visible value for the latest request. */
    fun complete(request: Long, resource: T?): Boolean {
        if (request != requestId) {
            resource?.let(release)
            return false
        }
        if (resource == null) return false
        if (resource === value) return true

        retired = value?.let { Retirement(it) }
        value = resource
        return true
    }

    /** Releases resources replaced by successful requests. Safe to call repeatedly. */
    fun releaseRetired() {
        retired?.resource?.let(release)
        retired = null
    }

    /** Invalidates every in-flight request and releases the currently visible resource once. */
    fun clear() {
        requestId++
        value?.let(release)
        value = null
        releaseRetired()
    }
}

/** Frames a replaced resource stays alive after its replacement was published. */
private const val RETIRE_AFTER_FRAMES = 2

/**
 * The Compose wiring around [RetainedResourceState]: remembers the last resource [load] produced
 * and keeps it while a later request loads.
 *
 * [load] runs again whenever [owner] or one of [keys] changes; a request still in flight is
 * cancelled, so the latest one wins. The value it replaces is released [RETIRE_AFTER_FRAMES]
 * frames after the swap, and everything still held — the visible value and any retired one — is
 * released exactly once when the composable leaves the composition or [owner] changes (#2458).
 *
 * [release] is captured once per [owner]: pass a function bound to it.
 */
@Composable
internal fun <T : Any> rememberRetainedResource(
    owner: Any,
    vararg keys: Any?,
    release: (T) -> Unit,
    onState: ((AssetLoadState) -> Unit)? = null,
    load: suspend (onFailure: (Throwable) -> Unit) -> T?,
): T? {
    val state = remember(owner) { RetainedResourceState(release) }
    val observer by rememberUpdatedState(onState)
    LaunchedEffect(owner, *keys) {
        val request = state.beginRequest()
        observer?.invoke(AssetLoadState.Loading)
        // Never start a third allocation while the previous two still overlap.
        while (state.retired != null) withFrameNanos { }
        // Keep the cause local to this request. A canceled load must never notify a new observer.
        var failure: Throwable? = null
        val resource = load { if (failure == null) failure = it }
        if (!isActive) {
            resource?.let(release)
            return@LaunchedEffect
        }
        // Publish before notifying. A replacement can fail while state.value is still non-null.
        state.complete(request, resource)
        observer?.invoke(
            if (resource != null) AssetLoadState.Available
            else AssetLoadState.Failed(failure ?: IllegalArgumentException("The loader returned no asset"))
        )
    }
    if (state.retired != null) LaunchedEffect(state.retired) {
        // Keep the replaced resource alive until its consumer has observed the new value and
        // presented it. Two frame boundaries avoid destroying the old one in the apply phase
        // that schedules the swap.
        repeat(RETIRE_AFTER_FRAMES) { withFrameNanos { } }
        state.releaseRetired()
    }
    DisposableEffect(state) {
        // Compose applies disposal and launches effects on Main, which is also Filament's JNI
        // owner thread. clear() invalidates a result that finishes while this leaves composition.
        onDispose(state::clear)
    }
    return state.value
}
