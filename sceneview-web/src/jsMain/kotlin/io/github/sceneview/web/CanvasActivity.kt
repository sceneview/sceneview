package io.github.sceneview.web

import kotlinx.browser.document
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.events.Event

/** Rendering demand belongs to one canvas, independently of the caller's start/stop switch. */
internal class CanvasActivity(
    canvas: HTMLCanvasElement,
    changed: () -> Unit,
    snapshot: () -> Unit,
) {
    private var intersects = true
    private var hasSize = true
    private var tabVisible = document.asDynamic().visibilityState != "hidden"
    var streamRequested = false
        private set
    val visible: Boolean get() = intersects && hasSize && tabVisible
    val active: Boolean get() = visible || streamRequested

    private val onVisibility: (Event) -> Unit = {
        tabVisible = document.asDynamic().visibilityState != "hidden"
        changed()
    }
    private val intersectionObserver: dynamic
    private val resizeObserver: dynamic
    private val restore = watchCaptures(canvas, snapshot) {
        streamRequested = true
        changed()
    }

    init {
        document.addEventListener("visibilitychange", onVisibility)
        // A zero-area canvas can stay intersecting as it expands. Each observer
        // owns one signal, assumed true until the browser says otherwise.
        val intersect: (dynamic) -> Unit = { entries ->
            val entry = entries[entries.length - 1]
            intersects = entry.isIntersecting != false && entry.intersectionRatio != 0
            changed()
        }
        intersectionObserver = js("""
            typeof IntersectionObserver === 'undefined' ? null :
                new IntersectionObserver(intersect, { threshold: [0, 0.000001] })
        """)
        intersectionObserver?.observe(canvas)
        val resize: (dynamic) -> Unit = { entries ->
            val rect = entries[entries.length - 1].contentRect
            hasSize = rect.width != 0 && rect.height != 0
            changed()
        }
        resizeObserver = js("typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(resize)")
        resizeObserver?.observe(canvas)
    }

    fun dispose() {
        intersectionObserver?.disconnect()
        resizeObserver?.disconnect()
        document.removeEventListener("visibilitychange", onVisibility)
        restore()
    }
}

/** Wrap only this canvas. A failed native captureStream() must not keep the viewer awake. */
private fun watchCaptures(canvas: HTMLCanvasElement, snapshot: () -> Unit, capture: () -> Unit): () -> Unit = js("""
    (function() {
        var restore = [];
        ['captureStream', 'toDataURL', 'toBlob'].forEach(function(name) {
            var original = canvas[name];
            if (typeof original !== 'function') return;
            var stream = name === 'captureStream';
            var own = Object.getOwnPropertyDescriptor(canvas, name);
            function wrapped() {
                if (this === canvas && !stream) snapshot();
                var result = original.apply(this, arguments);
                if (this === canvas && stream) capture();
                return result;
            }
            try { Object.defineProperty(canvas, name, { configurable: true, writable: true, value: wrapped }); }
            catch (_) { return; }
            restore.push(function() {
                if (canvas[name] !== wrapped) return;
                if (own) Object.defineProperty(canvas, name, own);
                else delete canvas[name];
            });
        });
        return function() { restore.forEach(function(fn) { fn(); }); };
    })()
""")
