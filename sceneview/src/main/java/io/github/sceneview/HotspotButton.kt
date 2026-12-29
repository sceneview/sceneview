package io.github.sceneview

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.sceneview.node.ModelNode

internal class HotspotState(
    private val selection: MutableState<HotspotState?>,
    val target: Int,
    private val model: ModelNode? = null,
) {
    var point by mutableStateOf<IntOffset?>(null)
        private set
    var bounds by mutableStateOf(IntRect.Zero)
        private set
    val expanded get() = selection.value === this

    // The side and scroll position belong to one opening, even while the point is hidden.
    lateinit var scrollState: ScrollState
        private set
    private enum class Side { Below, Above, Left, Right }
    private var side: Side? = null
    private var center = IntOffset.Zero

    fun show(pixel: IntOffset, area: IntRect, modelCenter: IntOffset = area.center) {
        val left = pixel.x - target / 2
        val top = pixel.y - target / 2
        if (left < area.left || left + target > area.right || top < area.top || top + target > area.bottom) {
            return hide()
        }
        center = modelCenter
        bounds = area
        point = pixel
    }

    /** Behind the model or lost by AR for a moment: an open note comes back with its point. */
    fun hide() {
        point = null
    }

    fun close() {
        point = null
        closeNote()
    }

    fun closeNote() {
        if (expanded) selection.value = null
    }

    fun toggle() = click(null)

    fun click(onClick: (() -> Unit)?) {
        // A frame can hide the button between a press and its click.
        if (point == null) return
        model?.collisionSystem?.lastHotspotClick = Any()
        if (onClick != null) {
            onClick()
        } else if (expanded) {
            selection.value = null
        } else {
            side = null
            scrollState = ScrollState(0)
            selection.value = this
        }
    }

    /** Keep the whole touch target clear. All four directions are physical, including in RTL. */
    fun noteRoom(p: IntOffset, area: IntRect, preferred: IntSize, minimum: IntSize): IntRect? {
        val left = p.x - target / 2
        val top = p.y - target / 2
        var current: IntRect? = null
        var best: Side? = null
        var room: IntRect? = null
        var fits = false
        var direction = Int.MIN_VALUE
        for (candidate in Side.entries) {
            val space = when (candidate) {
                Side.Above -> area.copy(bottom = top)
                Side.Below -> area.copy(top = top + target)
                Side.Left -> area.copy(right = left)
                Side.Right -> area.copy(left = left + target)
            }
            if (space.width < minimum.width || space.height < minimum.height) continue
            val full = space.width >= preferred.width && space.height >= preferred.height
            // Only a full fit elsewhere can displace a still readable note.
            if (candidate == side) {
                if (full) return space
                current = space
            }
            val outward = when (candidate) {
                Side.Above -> center.y - p.y
                Side.Below -> p.y - center.y
                Side.Left -> center.x - p.x
                Side.Right -> p.x - center.x
            }
            if ((full && !fits) || (full == fits && outward > direction)) {
                best = candidate
                room = space
                fits = full
                direction = outward
            }
        }
        if (!fits && current != null) return current
        if (best != null) side = best
        return room
    }
}

private val Ink = Color(0xFF101827)
private val Cobalt = Color(0xFF1346D1)
private val NoteHorizontalPadding = 14.dp
private val NoteVerticalPadding = 10.dp
private val NoteFontSize = 15.sp
private val NoteLineHeight = 20.sp

/** No invisible clickable or semantics node. Movement only invalidates placement while closed. */
@Composable
internal fun HotspotButton(state: HotspotState, text: String, number: Int?, onClick: (() -> Unit)? = null) {
    // An action takes the place of the note. One left open closes for good, even out of sight.
    if (onClick != null) SideEffect { state.closeNote() }
    val visible by remember(state) { derivedStateOf { state.point != null } }
    if (!visible) return
    val target = state.target
    val open = state.expanded && onClick == null
    Layout(
        modifier = Modifier.fillMaxSize().zIndex(if (open) 1f else 0f),
        content = {
            Box(
                Modifier.clickable(role = Role.Button) {
                    state.click(onClick)
                }.semantics {
                    contentDescription = if (number == null) text else "$number. $text"
                    // TalkBack reads "Not selected" for a closed note. An action has no such state.
                    if (onClick == null) selected = open
                },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(30.dp).shadow(3.dp, CircleShape)
                        .background(if (open) Ink else Cobalt, CircleShape)
                        .border(2.dp, Color.White, CircleShape).padding(4.dp)
                        .clearAndSetSemantics { },
                    contentAlignment = Alignment.Center,
                ) {
                    if (number == null) Box(Modifier.size(8.dp).background(Color.White, CircleShape)) else BasicText(
                        number.toString(),
                        style = TextStyle(color = Color.White, fontWeight = FontWeight.Bold),
                        autoSize = TextAutoSize.StepBased(8.sp, 16.sp),
                        maxLines = 1,
                    )
                }
            }
            if (open) {
                val shape = RoundedCornerShape(12.dp)
                BasicText(
                    text,
                    style = TextStyle(color = Color.White, fontSize = NoteFontSize, lineHeight = NoteLineHeight),
                    modifier = Modifier.shadow(4.dp, shape).background(Ink, shape)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .verticalScroll(state.scrollState)
                        .clickable { state.toggle() }
                        .padding(horizontal = NoteHorizontalPadding, vertical = NoteVerticalPadding),
                )
            }
        },
    ) { children, constraints ->
        val button = children.first().measure(Constraints.fixed(target, target))
        // A closed button reads its position only during placement, so following a moving
        // part doesn't recompose or remeasure it. An open note also needs the available space.
        val anchor = if (open) state.point else null
        val maxNoteWidth = 248.dp.roundToPx()
        val room = anchor?.let { p ->
            val area = state.bounds.deflate(16.dp.roundToPx())
            val width = minOf(maxNoteWidth, area.width)
            val textWidth = children[1].maxIntrinsicWidth(Constraints.Infinity)
            val padding = 2 * NoteVerticalPadding.roundToPx()
            val line = NoteLineHeight.roundToPx()
            // Prefer the actual note up to three lines. A scrollable note still needs a
            // readable line and several characters at the user's font scale.
            val preferred = IntSize(
                minOf(width, textWidth),
                minOf(padding + 3 * line, children[1].minIntrinsicHeight(width)),
            )
            val minimum = IntSize(
                minOf(textWidth, 2 * NoteHorizontalPadding.roundToPx() + 4 * NoteFontSize.roundToPx()),
                minOf(preferred.height, padding + line),
            )
            state.noteRoom(p, area, preferred, minimum) ?: run {
                val compact = state.bounds.deflate(4.dp.roundToPx())
                // If even one line cannot fit beside the button, tap the note itself to close it.
                state.noteRoom(p, compact, preferred, minimum) ?: compact
            }
        }
        val note = room?.let {
            children[1].measure(Constraints(maxWidth = minOf(maxNoteWidth, it.width), maxHeight = it.height))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val p = state.point ?: return@layout
            button.place(p.x - target / 2, p.y - target / 2)
            if (note != null && room != null) {
                note.place(
                    (p.x - note.width / 2).coerceIn(room.left, room.right - note.width),
                    (p.y - note.height / 2).coerceIn(room.top, room.bottom - note.height),
                )
            }
        }
    }
}
