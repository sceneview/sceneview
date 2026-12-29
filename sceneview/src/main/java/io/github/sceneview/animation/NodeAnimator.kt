package io.github.sceneview.animation

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import io.github.sceneview.math.quaternion
import io.github.sceneview.node.Node

/**
 * Factory for Android [android.animation.Animator]s that drive a [Node]'s transform.
 *
 * Each function builds an animator interpolating through the supplied keyframe values; start
 * it like any other Android animator (`.apply { duration = ...; start() }`). The animators
 * update node properties on each frame, so they must be started and run on the main thread.
 *
 * The node ends on the last value, at once when the user turned the animations of the phone off.
 * An update listener that you add runs after the node moved, so what it writes to the node stays.
 */
object NodeAnimator {

    /**
     * Builds an [AnimatorSet] that animates [node]'s position, rotation and scale together
     * through the given [transforms] keyframes.
     */
    fun ofTransform(node: Node, vararg transforms: Transform) = AnimatorSet().apply {
        playTogether(
            ofPosition(node, *transforms.map { it.position }.toTypedArray()),
            ofQuaternion(node, *transforms.map { it.quaternion }.toTypedArray()),
            ofScale(node, *transforms.map { it.scale }.toTypedArray())
        )
    }

    /**
     * Builds an [ObjectAnimator] that interpolates [node]'s [Node.position] through the given
     * [positions] keyframes.
     */
    fun ofPosition(node: Node, vararg positions: Position): ObjectAnimator =
        ofFloat3(node.position, positions) { node.position = it }

    /**
     * Builds an [ObjectAnimator] that interpolates [node]'s [Node.quaternion] through the
     * given [quaternions] keyframes. Prefer this over [ofRotation] for smooth rotation that
     * avoids gimbal lock and shortest-path issues.
     */
    fun ofQuaternion(node: Node, vararg quaternions: Quaternion): ObjectAnimator {
        val target = Quaternion(node.quaternion)
        return ObjectAnimator.ofPropertyValuesHolder(
            target,
            PropertyValuesHolder.ofFloat("x", *quaternions.map { it.x }.toFloatArray()),
            PropertyValuesHolder.ofFloat("y", *quaternions.map { it.y }.toFloatArray()),
            PropertyValuesHolder.ofFloat("z", *quaternions.map { it.z }.toFloatArray()),
            PropertyValuesHolder.ofFloat("w", *quaternions.map { it.w }.toFloatArray())
        ).apply {
            addUpdateListener { animator ->
                target.x = animator.component("x")
                target.y = animator.component("y")
                target.z = animator.component("z")
                target.w = animator.component("w")
                node.quaternion = Quaternion(target)
            }
        }
    }

    /**
     * Builds an [ObjectAnimator] that interpolates [node]'s [Node.rotation] (Euler angles in
     * degrees) through the given [rotations] keyframes. For continuous spins use [ofQuaternion]
     * instead.
     */
    fun ofRotation(node: Node, vararg rotations: Rotation): ObjectAnimator =
        ofFloat3(node.rotation, rotations) { node.rotation = it }

    /**
     * Builds an [ObjectAnimator] that interpolates [node]'s [Node.scale] through the given
     * [scales] keyframes.
     */
    fun ofScale(node: Node, vararg scales: Scale): ObjectAnimator =
        ofFloat3(node.scale, scales) { node.scale = it }

    /** Moves a copy of [start] through [keyframes] and hands it to [onUpdate] at every frame. */
    private fun ofFloat3(start: Float3, keyframes: Array<out Float3>, onUpdate: (Float3) -> Unit): ObjectAnimator {
        val target = Float3(start)
        return ObjectAnimator.ofPropertyValuesHolder(
            target,
            PropertyValuesHolder.ofFloat("x", *keyframes.map { it.x }.toFloatArray()),
            PropertyValuesHolder.ofFloat("y", *keyframes.map { it.y }.toFloatArray()),
            PropertyValuesHolder.ofFloat("z", *keyframes.map { it.z }.toFloatArray())
        ).apply {
            addUpdateListener { animator ->
                target.x = animator.component("x")
                target.y = animator.component("y")
                target.z = animator.component("z")
                onUpdate(Float3(target))
            }
        }
    }

    /**
     * What the property called [name] is worth on this frame. Android writes it to the target after the
     * update listeners: there, they would find the frame before, and never the last one.
     *
     * The listeners still use the target, as the animator only holds it weakly.
     */
    private fun ValueAnimator.component(name: String) = getAnimatedValue(name) as Float
}
