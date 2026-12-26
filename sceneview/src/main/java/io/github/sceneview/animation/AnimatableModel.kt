package io.github.sceneview.animation

import android.animation.ObjectAnimator
import android.animation.ValueAnimator

/**
 * A model that [ModelAnimation]s can move, for example through the
 * [com.google.android.filament.gltfio.Animator] of a glTF asset.
 *
 * It decides when a change reaches the renderer: as soon as an animation moves, or once per frame so that
 * parents are updated before their children. See [applyAnimationChange].
 */
interface AnimatableModel {

    /**
     * The animation at [animationIndex], zero-based.
     *
     * @throws IndexOutOfBoundsException when there is none.
     */
    fun getAnimation(animationIndex: Int): ModelAnimation

    /** Number of animations in the model. */
    fun getAnimationCount(): Int

    /** Called by [animation] when its position changed. */
    fun onModelAnimationChanged(animation: ModelAnimation) {
        if (applyAnimationChange(animation)) animation.setDirty(false)
    }

    /**
     * Applies the position of [animation] to the model, or leaves it for a later frame callback.
     *
     * @return true when the change is applied, false to keep the animation dirty ([ModelAnimation.isDirty]).
     */
    fun applyAnimationChange(animation: ModelAnimation): Boolean

    /** The animation called [name], or null. */
    fun getAnimation(name: String): ModelAnimation? {
        val index = getAnimationIndex(name)
        return if (index != -1) getAnimation(index) else null
    }

    /**
     * The animation called [name].
     *
     * @throws NullPointerException when there is none.
     */
    fun getAnimationOrThrow(name: String): ModelAnimation =
        getAnimation(name) ?: throw NullPointerException("No animation found with the given name")

    /** Zero-based index of the animation called [name], or -1. */
    fun getAnimationIndex(name: String): Int =
        (0 until getAnimationCount()).firstOrNull { getAnimation(it).getName() == name } ?: -1

    /** Name of the animation at [animationIndex]. See [ModelAnimation.getName]. */
    fun getAnimationName(animationIndex: Int): String = getAnimation(animationIndex).getName()

    /** Names of all the animations, in index order. See [ModelAnimation.getName]. */
    fun getAnimationNames(): List<String> = List(getAnimationCount()) { getAnimation(it).getName() }

    /** Whether the model has at least one animation. */
    fun hasAnimations(): Boolean = getAnimationCount() > 0

    /** Moves every animation to [timePosition], in seconds. See [ModelAnimation.setTimePosition]. */
    fun setAnimationsTimePosition(timePosition: Float) {
        for (i in 0 until getAnimationCount()) getAnimation(i).setTimePosition(timePosition)
    }

    /** Moves every animation to the frame [framePosition]. See [ModelAnimation.setFramePosition]. */
    fun setAnimationsFramePosition(framePosition: Int) {
        for (i in 0 until getAnimationCount()) getAnimation(i).setFramePosition(framePosition)
    }

    /**
     * An animator that plays all the animations together. Call [ObjectAnimator.start] on it.
     *
     * @see ModelAnimator.ofAllAnimations
     */
    fun animate(repeat: Boolean): ObjectAnimator {
        val animator = ModelAnimator.ofAllAnimations(this)
        if (repeat) {
            animator.repeatCount = ValueAnimator.INFINITE
        }
        return animator
    }

    /**
     * An animator that plays the animations called [animationNames] together. Call [ObjectAnimator.start] on it.
     *
     * @see ModelAnimator.ofAnimation
     */
    fun animate(vararg animationNames: String): ObjectAnimator = ModelAnimator.ofAnimation(this, *animationNames)

    /**
     * An animator that plays the animations at the zero-based [animationIndexes] together. Call
     * [ObjectAnimator.start] on it.
     *
     * @see ModelAnimator.ofAnimation
     */
    fun animate(vararg animationIndexes: Int): ObjectAnimator = ModelAnimator.ofAnimation(this, *animationIndexes)

    /**
     * An animator that plays [animations] together. Call [ObjectAnimator.start] on it.
     *
     * @see ModelAnimator.ofAnimation
     */
    fun animate(vararg animations: ModelAnimation): ObjectAnimator = ModelAnimator.ofAnimation(this, *animations)
}
