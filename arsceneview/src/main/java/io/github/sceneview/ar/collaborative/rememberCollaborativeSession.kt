package io.github.sceneview.ar.collaborative

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * Creates and remembers a [CollaborativeSession] bound to the composable
 * lifecycle.
 *
 * The session is [CollaborativeSession.start]ed in a [DisposableEffect] and
 * [CollaborativeSession.stop]ped — broadcasting a `bye` to peers — when the
 * composable leaves the tree. This mirrors [io.github.sceneview.ar.rerun.rememberRerunBridge]:
 * a lifecycle-bound helper so the I/O scope is never leaked across recompositions.
 *
 * ### Transport ownership
 *
 * If you pass [closeTransportOnDispose] `= true` (the default) the helper also
 * closes the [transport] when the composable leaves the tree, or when a
 * different [transport] instance is passed. Pass `false` when the transport
 * outlives the composable (e.g. a Nearby Connections link shared by several
 * screens). Each transport uses the last flag supplied for it.
 *
 * Changing [displayName] or [poseRateHz] replaces the session — the previous
 * one is stopped, the new one started — on the **same** transport: the
 * transport is neither closed nor re-created, so its connections survive.
 *
 * ### Typical usage
 *
 * ```kotlin
 * @Composable
 * fun MultiplayerARScreen() {
 *     // Loopback for a single-process demo / test; swap for a real transport
 *     // (Nearby Connections, Firebase, WebRTC) in production.
 *     val transport = remember { LoopbackCollaborativeTransport.LoopbackHub().join("me") }
 *     val session = rememberCollaborativeSession(transport, displayName = "Alice")
 *
 *     ARSceneView(
 *         modifier = Modifier.fillMaxSize(),
 *         onSessionUpdated = { _, frame -> session.onFrame(frame) },
 *     ) {
 *         // Parent collaborative content to session.sharedAnchorNode and
 *         // reconcile against session.placedNodes / session.participants.
 *     }
 * }
 * ```
 *
 * @param transport               the [CollaborativeTransport] relaying peer messages.
 * @param displayName             a human-readable name broadcast to peers.
 *   Defaults to the transport's local peer id.
 * @param poseRateHz              camera-pose broadcast rate. Default
 *   [CollaborativeSession.DEFAULT_POSE_RATE_HZ].
 * @param closeTransportOnDispose close [transport] when the composable is
 *   disposed. Default `true`.
 */
@Composable
public fun rememberCollaborativeSession(
    transport: CollaborativeTransport,
    displayName: String = transport.localPeerId,
    poseRateHz: Int = CollaborativeSession.DEFAULT_POSE_RATE_HZ,
    closeTransportOnDispose: Boolean = true,
): CollaborativeSession {
    // Rebuild the session if any session-defining input changes. The transport
    // identity is a key so swapping transports gives a fresh session.
    val session = remember(transport, displayName, poseRateHz) {
        CollaborativeSession(
            transport = transport,
            displayName = displayName,
            poseRateHz = poseRateHz,
        )
    }

    // Declared BEFORE the session effect on purpose. Effects are disposed in
    // reverse declaration order, so on exit (or on a transport swap) the
    // session says `bye` and unsubscribes first, and only then is the transport
    // closed. Keyed on the transport alone: a session rebuilt for a new
    // displayName / poseRateHz must not close the transport it still uses.
    val closeTransport by key(transport) { rememberUpdatedState(closeTransportOnDispose) }
    DisposableEffect(transport) {
        onDispose {
            if (closeTransport) {
                transport.close()
            }
        }
    }

    DisposableEffect(session) {
        session.start()
        onDispose {
            session.stop()
        }
    }

    return session
}
