package io.github.sceneview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex

internal class HotspotState(private val selection: MutableState<HotspotState?>, val target: Int) {
    var point by mutableStateOf<IntOffset?>(null)
        private set
    var bounds by mutableStateOf(IntRect.Zero)
        private set
    val expanded get() = selection.value === this

    fun show(pixel: IntOffset, area: IntRect) {
        val left = pixel.x - target / 2
        val top = pixel.y - target / 2
        if (left < area.left || left + target > area.right || top < area.top || top + target > area.bottom) {
            return hide()
        }
        bounds = area
        point = pixel
    }

    /** Behind the model or lost by AR for a moment: an open note comes back with its point. */
    fun hide() {
        point = null
    }

    fun close() {
        point = null
        if (expanded) selection.value = null
    }

    fun toggle() {
        // A frame can hide the button between a press and its click.
        if (point != null) selection.value = if (expanded) null else this
    }
}

private val Ink = Color(0xFF101827)
private val Cobalt = Color(0xFF1346D1)

/** No invisible clickable or semantics node. Movement only invalidates placement while closed. */
@Composable
internal fun HotspotButton(state: HotspotState, text: String, number: Int?) {
    val visible by remember(state) { derivedStateOf { state.point != null } }
    if (!visible) return
    val target = state.target
    val open = state.expanded
    Layout(
        modifier = Modifier.fillMaxSize().zIndex(if (open) 1f else 0f),
        content = {
            Box(
                Modifier.clickable(role = Role.Button) { state.toggle() }
                    .semantics {
                        contentDescription = if (number == null) text else "$number. $text"
                        selected = open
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
                    style = TextStyle(color = Color.White, fontSize = 15.sp, lineHeight = 20.sp),
                    modifier = Modifier.shadow(4.dp, shape).background(Ink, shape)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .verticalScroll(rememberScrollState())
                        .clickable { state.toggle() }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        },
    ) { children, constraints ->
        val button = children.first().measure(Constraints.fixed(target, target))
        // A closed button reads its position only during placement, so following a moving
        // part doesn't recompose or remeasure it. An open note also needs the available space.
        val anchor = if (open) state.point else null
        val room = anchor?.let { p ->
            val area = state.bounds
            val left = p.x - target / 2
            val top = p.y - target / 2
            val above = top - area.top
            val below = area.bottom - top - target
            val before = left - area.left
            val after = area.right - left - target
            // In landscape a note can fit beside the button when it won't fit above or below.
            when {
                maxOf(above, below) < 80.dp.roundToPx() && maxOf(before, after) >= 120.dp.roundToPx() ->
                    if (before > after) area.copy(right = left) else area.copy(left = left + target)
                maxOf(above, below) < 40.dp.roundToPx() -> area // Tap the note itself to dismiss.
                // Below while it fits there: in AR, a point in the middle would make it jump.
                below >= minOf(above, 80.dp.roundToPx()) -> area.copy(top = top + target)
                else -> area.copy(bottom = top)
            }
        }
        val note = room?.let {
            children[1].measure(Constraints(maxWidth = minOf(248.dp.roundToPx(), it.width), maxHeight = it.height))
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
