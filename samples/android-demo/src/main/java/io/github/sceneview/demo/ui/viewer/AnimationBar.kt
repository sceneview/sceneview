package io.github.sceneview.demo.ui.viewer

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.sceneview.demo.R
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.sample.ui.StudioSlider

private val GENERIC_CLIP_REGEX = Regex(
    "^(?:anim|animation|take|clip)[_\\s-]*\\d+$|^mixamo\\.com$",
    RegexOption.IGNORE_CASE,
)

/** Turns opaque exporter IDs (`Anim_0`, `Take 001`, `mixamo.com`) into clean labels. */
internal fun humanizeAnimationClipName(
    raw: String,
    index: Int,
    fallback: String = "Clip ${index + 1}",
): String {
    val trimmed = raw.trim()
    val normalized = trimmed
        .replace(Regex("[_-]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
    if (normalized.isEmpty() || GENERIC_CLIP_REGEX.matches(trimmed) || GENERIC_CLIP_REGEX.matches(normalized)) {
        return fallback
    }
    return normalized
        .split(' ')
        .joinToString(" ") { word ->
            word.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase() else ch.toString() }
        }
}

@Composable fun AnimationBar(clipNames: List<String>, selectedClip: Int, playing: Boolean, progress: Float, onPlayingChange: (Boolean) -> Unit, onClipChange: (Int) -> Unit, onProgressChange: (Float) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val clipFallback = stringResource(R.string.viewer_animation_clip_fallback, selectedClip + 1)
    val playContentDescription = stringResource(
        if (playing) R.string.viewer_animation_pause else R.string.viewer_animation_play,
    )
    val scrubDescription = stringResource(R.string.demo_animation_physics_scrub)
    // 16 dp gutters keep the scrubber thumb off the screen edge; the scaffold stacks this slot above the dock band.
    Surface(Modifier.fillMaxWidth().padding(horizontal = SceneViewTokens.Space.md), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = SceneViewTokens.Space.sm, vertical = SceneViewTokens.Space.xs), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs)) {
            IconButton(onClick = { onPlayingChange(!playing) }, modifier = Modifier.size(SceneViewTokens.Layout.viewerAnimationButton)) { Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, playContentDescription) }
            Box {
                TextButton(onClick = { menu = true }) {
                    Text(clipNames.getOrNull(selectedClip) ?: clipFallback)
                }
                // One clip plays at a time: the menu ticks the one on screen.
                DropdownMenu(menu, { menu = false }) {
                    clipNames.forEachIndexed { i, name ->
                        DropdownMenuItem(
                            text = { Text(name) },
                            onClick = { onClipChange(i); menu = false },
                            leadingIcon = {
                                if (i == selectedClip) Icon(Icons.Filled.Check, null)
                                else Spacer(Modifier.size(SceneViewTokens.Space.lg))
                            },
                        )
                    }
                }
            }
            StudioSlider(
                value = progress,
                onValueChange = onProgressChange,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = SceneViewTokens.Space.sm)
                    .semantics { contentDescription = scrubDescription },
            )
        }
    }
}
