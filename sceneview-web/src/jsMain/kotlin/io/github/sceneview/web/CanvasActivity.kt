package io.github.sceneview.web

import kotlinx.browser.document
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.events.Event

/** Rendering demand belongs to one canvas, independently of the caller's start/stop switch. */
internal class CanvasActivity(
    canvas: HTMLCanvasElement,
    private val changed: () -> Unit,
    snapshot: () -> Unit,
) {
    private var onScreen = true
    var tabVisible: Boolean = document.asDynamic().visibilityState != "hidden"
        private set
    val visible: Boolean get() = onScreen && tabVisible

    private val onVisibility: (Event) -> Unit = {
        tabVisible = document.asDynamic().visibilityState != "hidden"
        changed()
    }
    private val observer: dynamic
    private val tracks = mutableListOf<dynamic>()
    private val restore: () -> Unit

    init {
        document.addEventListener("visibilitychange", onVisibility)
        // The extra threshold distinguishes touching an edge from a visible sliver.
        val intersect: (dynamic) -> Unit = { entries ->
            val entry = entries[entries.length - 1]
            onScreen = entry.isIntersecting && entry.intersectionRect.width > 0 && entry.intersectionRect.height > 0
            changed()
        }
        observer = js("""
            typeof IntersectionObserver === 'undefined' ? null :
                new IntersectionObserver(intersect, { threshold: [0, 0.000001] })
        """)
        observer?.observe(canvas)
        restore = watchCaptures(canvas, snapshot) { track ->
            tracks.add(track)
            changed()
        }
    }

    // MediaStreamTrack.stop() sets readyState without dispatching 'ended'.
    // Check on the loop that the track keeps alive, without a timer or a stop hook.
    fun capturing(): Boolean {
        for (i in tracks.lastIndex downTo 0) {
            if (tracks[i].readyState == "ended") tracks.removeAt(i)
        }
        return tracks.isNotEmpty()
    }

    fun dispose() {
        observer?.disconnect()
        document.removeEventListener("visibilitychange", onVisibility)
        restore()
        tracks.clear()
    }
}

/**
 * The DOM has no "capture started" event. Wrap only this canvas, preserving
 * native arguments, exceptions and any methods the host installed itself.
 */
private fun watchCaptures(
    canvas: HTMLCanvasElement,
    snapshot: () -> Unit,
    capture: (dynamic) -> Unit,
): () -> Unit = js("""
    (function() {
        var restore = [];
        function wrap(name, before, after) {
            var original = canvas[name];
            if (typeof original !== 'function') return;
            var own = Object.getOwnPropertyDescriptor(canvas, name);
            function wrapped() {
                if (this === canvas && before) before();
                var result = original.apply(this, arguments);
                if (this === canvas && after) after(result);
                return result;
            }
            try { Object.defineProperty(canvas, name, { configurable: true, writable: true, value: wrapped }); }
            catch (_) { return; }
            restore.push(function() {
                if (canvas[name] !== wrapped) return;
                if (own) Object.defineProperty(canvas, name, own);
                else delete canvas[name];
            });
        }
        wrap('captureStream', null, function(stream) { stream.getVideoTracks().forEach(capture); });
        wrap('toDataURL', snapshot);
        wrap('toBlob', snapshot);
        return function() { restore.forEach(function(fn) { fn(); }); };
    })()
""")
