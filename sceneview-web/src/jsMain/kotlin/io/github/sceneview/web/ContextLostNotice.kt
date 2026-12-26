package io.github.sceneview.web

import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event

/**
 * What a visitor sees in place of a canvas whose WebGL context is lost: one sentence and a
 * button that reloads the page. A lost canvas shows nothing at all; without this the page is
 * left with a blank rectangle.
 *
 * The notice is the canvas's next sibling and follows it: same box, same stacking level,
 * hidden while the canvas has no size, and re-laid out when the canvas or the window changes
 * size. A canvas carries at most one, whichever viewer put it there. It needs nothing from
 * the page's CSS.
 */
internal class ContextLostNotice(private val canvas: HTMLCanvasElement) {
    private var notice: HTMLElement? = null
    private var text: HTMLElement? = null
    private var reload: HTMLElement? = null
    private var resizeObserver: dynamic = null
    private val layoutListener: (Event) -> Unit = { layout() }

    fun show() {
        if (notice != null) return
        val parent = canvas.parentNode ?: return
        val document = canvas.ownerDocument ?: return
        // A viewer rebuilt on this canvas without disposing of the one before leaves its notice.
        (canvas.asDynamic()[OWNER_PROPERTY] as? ContextLostNotice)?.remove()
        canvas.asDynamic()[OWNER_PROPERTY] = this

        val box = document.createElement("div") as HTMLElement
        box.setAttribute("role", "alert")
        box.setAttribute("lang", "en")
        box.setAttribute(MARKER_ATTRIBUTE, "")
        val sentence = document.createElement("div") as HTMLElement
        val button = document.createElement("button") as HTMLElement
        button.setAttribute("type", "button")
        button.textContent = "Reload"
        button.addEventListener("click", { window.location.reload() })
        box.appendChild(sentence)
        box.appendChild(button)
        notice = box
        text = sentence
        reload = button
        layout()
        parent.insertBefore(box, canvas.nextSibling)

        // A size change of the canvas (a rotated phone, a panel that opens, `display: none`
        // lifted) and a window resize that moves it without resizing it.
        if (jsTypeOf(window.asDynamic().ResizeObserver) == "function") {
            val callback: () -> Unit = { layout() }
            resizeObserver = js("new ResizeObserver(callback)")
            resizeObserver.observe(canvas)
        }
        window.addEventListener("resize", layoutListener)
    }

    fun remove() {
        val box = notice ?: return
        resizeObserver?.disconnect()
        resizeObserver = null
        window.removeEventListener("resize", layoutListener)
        box.parentNode?.removeChild(box)
        notice = null
        text = null
        reload = null
        if (canvas.asDynamic()[OWNER_PROPERTY] === this) canvas.asDynamic()[OWNER_PROPERTY] = null
    }

    /** Puts the notice over the canvas as it is laid out now. */
    private fun layout() {
        val box = notice ?: return
        val width = canvas.offsetWidth
        val height = canvas.offsetHeight
        if (width <= 0 || height <= 0) {
            // A canvas that is not laid out (`display: none`, a closed panel) has no place to cover.
            box.setAttribute("style", "display:none;")
            return
        }
        val canvasStyle = window.getComputedStyle(canvas)
        // Over the canvas, not under it: a later sibling paints above at the same level.
        val zIndex = canvasStyle.zIndex.takeIf { it.isNotEmpty() && it != "auto" }
        val position = if (canvasStyle.position == "fixed") "fixed" else "absolute"
        // A thumbnail has no room for the sentence at reading size, nor for any at all below
        // a certain point: the button alone then, with the sentence as its tooltip.
        val isCompact = width < COMPACT_WIDTH || height < COMPACT_HEIGHT
        val isButtonOnly = width < BUTTON_ONLY_WIDTH || height < BUTTON_ONLY_HEIGHT
        box.setAttribute(
            "style",
            "position:$position;box-sizing:border-box;overflow:hidden;margin:0;display:flex;" +
                "flex-direction:column;align-items:center;justify-content:center;text-align:center;" +
                "left:${canvas.offsetLeft}px;top:${canvas.offsetTop}px;" +
                "width:${width}px;height:${height}px;" +
                (if (zIndex != null) "z-index:$zIndex;" else "") +
                (if (isCompact) "gap:6px;padding:6px;font:12px/1.3 system-ui,sans-serif;"
                else "gap:12px;padding:16px;font:14px/1.4 system-ui,sans-serif;") +
                "background:#14171c;color:#f2f4f7;",
        )
        text?.let {
            it.textContent = if (isCompact) SHORT_MESSAGE else MESSAGE
            it.setAttribute("style", if (isButtonOnly) "display:none;" else "max-width:100%;")
        }
        reload?.let {
            it.setAttribute("title", MESSAGE)
            it.setAttribute(
                "style",
                "font:inherit;flex:none;max-width:100%;border-radius:8px;border:1px solid #f2f4f7;" +
                    "background:transparent;color:inherit;cursor:pointer;" +
                    (if (isCompact) "padding:3px 10px;" else "padding:8px 16px;"),
            )
        }
    }

    companion object {
        const val MARKER_ATTRIBUTE = "data-sceneview-context-lost"
        const val MESSAGE = "This 3D view stopped: the browser reclaimed its graphics memory."
        const val SHORT_MESSAGE = "This 3D view stopped."
        private const val OWNER_PROPERTY = "__sceneviewContextLostNotice"
        private const val COMPACT_WIDTH = 280
        private const val COMPACT_HEIGHT = 160
        private const val BUTTON_ONLY_WIDTH = 150
        private const val BUTTON_ONLY_HEIGHT = 64
    }
}
