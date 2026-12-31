package io.github.sceneview.demo.common.placement

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.constrainHeight
import io.github.sceneview.ar.ARCoreAvailabilityOverlay
import io.github.sceneview.ar.ARCoreAvailabilityState
import io.github.sceneview.demo.demoChromeEndInset
import io.github.sceneview.demo.LocalDemoChromeBottomInset
import io.github.sceneview.demo.LocalDemoChromeBottomWidth
import io.github.sceneview.demo.LocalDemoChromeTopInset
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.theme.SceneViewTokens

/**
 * The SDK's "Couldn't start AR" / "Install Google Play Services for AR" card, placed for a
 * screen that keeps chrome on while it is up.
 *
 * The SDK centres that card in the scene. Under a [io.github.sceneview.demo.DemoScaffold] with
 * a mode pill the scene runs behind the pill and the dock, so the pill could cover "Try again"
 * in landscape (#4509). Centre the card between the identity row and the bottom controls.
 * In short windows, [coachStackSlot] can put it in the corner beside the controls.
 */
@Composable
internal fun BoxScope.PlacementAvailabilityOverlay(state: ARCoreAvailabilityState) {
    val chromeBottom = LocalDemoChromeBottomInset.current
    val chromeWidth = LocalDemoChromeBottomWidth.current
    val compactHeight = isDemoCompactHeight()
    val chromeTop = LocalDemoChromeTopInset.current
    val gutter = SceneViewTokens.Space.md
    BoxWithConstraints(
        modifier = Modifier
            .matchParentSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(end = demoChromeEndInset()),
    ) {
        val slot = coachStackSlot(
            compactHeight = compactHeight,
            cardShown = true,
            bandWidth = maxWidth,
            chromeWidth = chromeWidth,
            chromeBottom = chromeBottom,
            gutter = gutter,
            // The corner has the window's whole height, so the card's text can scroll there;
            // the band above the pill has room for little more than the button once the text
            // is large. The corner is taken as soon as it leaves the button's label its
            // minimum width — which grows with the font — around the SDK card's own margins.
            minWidth = SceneViewTokens.ArOverlay.sdkCardActionInsets +
                SceneViewTokens.ArOverlay.actionLabelMinWidth * LocalDensity.current.fontScale -
                gutter * 2,
            maxWidth = SceneViewTokens.ArOverlay.maxWidth,
        )
        Box(
            modifier = if (slot.besideChrome) {
                // The SDK card brings its own margin; the corner is the stack's width plus the
                // two gutters `coachStackSlot` set aside around it. Under the identity row:
                // its overflow button sits in this same corner.
                Modifier
                    .align(Alignment.CenterEnd)
                    .width(slot.width + gutter * 2)
                    .fillMaxHeight()
                    .padding(top = chromeTop)
            } else {
                Modifier
                    .fillMaxSize()
                    .padding(top = chromeTop, bottom = chromeBottom)
                    .then(if (compactHeight) Modifier.lendSdkCardMargin() else Modifier)
            },
        ) {
            ARCoreAvailabilityOverlay(state)
        }
    }
}

/**
 * Lets the card grow into its own margin when the band between the identity row and the mode pill is
 * shorter than the card: a short window, too narrow for the corner, at the largest text. The card then
 * ends on the band's edges, touching the pill without going under it. A card that fits is placed as
 * without this modifier. In a band shorter still, the SDK card gives up its padding before its button
 * (`fitAROverlayCard`, #4533).
 */
private fun Modifier.lendSdkCardMargin(): Modifier = layout { measurable, constraints ->
    val lent = if (constraints.hasBoundedHeight) SceneViewTokens.ArOverlay.sdkCardMargin.roundToPx() * 2 else 0
    val placeable = measurable.measure(constraints.copy(maxHeight = constraints.maxHeight + lent))
    val height = constraints.constrainHeight(placeable.height)
    layout(placeable.width, height) {
        placeable.place(0, (height - placeable.height) / 2)
    }
}
