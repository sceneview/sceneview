package io.github.sceneview.consumer

import androidx.compose.runtime.Composable
import com.google.ar.core.Anchor
import com.google.ar.core.Plane
import io.github.sceneview.*
import io.github.sceneview.ar.*
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.splat.*

/** Compile as a consumer, including the star imports used by older samples. */
@Suppress("unused")
@Composable
private fun tapCalls(place: (Anchor) -> Unit) {
    val gesture = rememberOnGestureListener(onSingleTapConfirmed = { _, node -> println(node) })
    rememberOnGestureListener({ _, _ -> })
    rememberOnGestureListener(onLongPress = { _, _ -> })
    val scan = rememberSplatCloud("scan.splat")
    ARSceneView(onTap = { it.createAnchorOrNull()?.let(place) }, onGestureListener = gesture) {
        scan?.let { SplatNode(splatCloud = it) }
    }
    ARSceneView(onTapOnPlane = { hit, plane ->
        if (plane.type == Plane.Type.HORIZONTAL_UPWARD_FACING) hit.createAnchorOrNull()?.let(place)
    })
    io.github.sceneview.ar.rememberOnGestureListener(onSingleTapConfirmed = { event, node ->
        if (node == null) println(event.x)
    })
    io.github.sceneview.splat.rememberSplatCloud(fileLocation = "scan.splat")
}
