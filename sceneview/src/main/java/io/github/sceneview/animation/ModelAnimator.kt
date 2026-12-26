package io.github.sceneview.animation

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder as AndroidPropertyValuesHolder
import android.animation.ValueAnimator
import android.util.Property
import android.view.animation.LinearInterpolator
import java.lang.ref.WeakReference

/**
 * Builds the [ObjectAnimator]s that play the [ModelAnimation]s of an [AnimatableModel]. To play every
 * animation of a model, [AnimatableModel.animate] is enough.
 *
 * - [ofAnimation] and [ofAllAnimations] play whole animations, together.
 * - [ofMultipleAnimations] returns one animator per animation, to sequence them in an
 *   [android.animation.AnimatorSet].
 * - [ofAnimationTime], [ofAnimationFrame] and [ofAnimationFraction] play part of one animation, in seconds,
 *   in frames or in fractions of its duration. With one value, it moves from its current position to that
 *   value. With several, it goes through them in order, evenly spread over the duration.
 * - [ofPropertyValuesHolder] plays any combination built with [PropertyValuesHolder].
 *
 * Every animator is linear, repeats forever (set `repeatCount = 0` to play it once) and waits for
 * [ObjectAnimator.start]. Those of [ofPropertyValuesHolder] have the platform's default duration. The others
 * last as long as their longest animation, which then plays at its original speed, and put their animations
 * back to time 0 when cancelled.
 *
 * ```kotlin
 * // Loop the walk cycle.
 * ModelAnimator.ofAnimation(model, "walk").start()
 *
 * // Open the door to 80 % and close it again, once.
 * ModelAnimator.ofAnimationFraction(model, "open", 0f, 0.8f, 0f).apply { repeatCount = 0 }.start()
 *
 * // Walk once, then run once.
 * AnimatorSet().apply {
 *     playSequentially(ModelAnimator.ofMultipleAnimations(model, "walk", "run").onEach { it.repeatCount = 0 })
 *     start()
 * }
 * ```
 *
 * Starting an animator cancels a running one only when both drive the same animations of the same model, in
 * the same order and unit (see [PropertyValuesHolder]). To go from "walk" to "run", cancel "walk" yourself.
 */
class ModelAnimator {

    companion object {

        /** Plays all the animations of [model] together. */
        @JvmStatic
        fun ofAllAnimations(model: AnimatableModel): ObjectAnimator =
            ofAnimation(model, *Array(model.getAnimationCount()) { model.getAnimation(it) })

        /** One animator per name of [animationNames], for an [android.animation.AnimatorSet]. */
        @JvmStatic
        fun ofMultipleAnimations(model: AnimatableModel, vararg animationNames: String): List<ObjectAnimator> =
            animationNames.map { ofAnimation(model, it) }

        /**
         * Plays the animations called [animationNames] together. See [ModelAnimation.getName].
         *
         * @throws IllegalArgumentException when [model] has no animation of that name.
         */
        @JvmStatic
        fun ofAnimation(model: AnimatableModel, vararg animationNames: String): ObjectAnimator =
            ofAnimation(model, *Array(animationNames.size) { getAnimationByName(model, animationNames[it]) })

        /** Plays the animations at the zero-based [animationIndexes] together. */
        @JvmStatic
        fun ofAnimation(model: AnimatableModel, vararg animationIndexes: Int): ObjectAnimator =
            ofAnimation(model, *Array(animationIndexes.size) { model.getAnimation(animationIndexes[it]) })

        /** Plays [animations] together. */
        @JvmStatic
        fun ofAnimation(model: AnimatableModel, vararg animations: ModelAnimation): ObjectAnimator =
            play(model, animations, *Array(animations.size) { PropertyValuesHolder.ofAnimation(animations[it]) })

        /**
         * Plays the animation called [animationName] through [times], in seconds.
         *
         * @see ofAnimationTime
         */
        @JvmStatic
        fun ofAnimationTime(model: AnimatableModel, animationName: String, vararg times: Float): ObjectAnimator =
            ofAnimationTime(model, getAnimationByName(model, animationName), *times)

        /**
         * Plays the animation at the zero-based [animationIndex] through [times], in seconds.
         *
         * @see ofAnimationTime
         */
        @JvmStatic
        fun ofAnimationTime(model: AnimatableModel, animationIndex: Int, vararg times: Float): ObjectAnimator =
            ofAnimationTime(model, model.getAnimation(animationIndex), *times)

        /** Plays [animation] through [times], in seconds from 0 to [ModelAnimation.getDuration]. */
        @JvmStatic
        fun ofAnimationTime(model: AnimatableModel, animation: ModelAnimation, vararg times: Float): ObjectAnimator =
            play(model, arrayOf(animation), PropertyValuesHolder.ofAnimationTime(animation, *times))

        /**
         * Plays the animation called [animationName] through [frames].
         *
         * @see ofAnimationFrame
         */
        @JvmStatic
        fun ofAnimationFrame(model: AnimatableModel, animationName: String, vararg frames: Int): ObjectAnimator =
            ofAnimationFrame(model, getAnimationByName(model, animationName), *frames)

        /**
         * Plays the animation at the zero-based [animationIndex] through [frames].
         *
         * @see ofAnimationFrame
         */
        @JvmStatic
        fun ofAnimationFrame(model: AnimatableModel, animationIndex: Int, vararg frames: Int): ObjectAnimator =
            ofAnimationFrame(model, model.getAnimation(animationIndex), *frames)

        /**
         * Plays [animation] through [frames], from 0 to [ModelAnimation.getFrameCount]. For a timeline
         * authored in frames: [ModelAnimation.getFrameRate] converts them to a time.
         */
        @JvmStatic
        fun ofAnimationFrame(model: AnimatableModel, animation: ModelAnimation, vararg frames: Int): ObjectAnimator =
            play(model, arrayOf(animation), PropertyValuesHolder.ofAnimationFrame(animation, *frames))

        /**
         * Plays the animation called [animationName] through [fractions].
         *
         * @see ofAnimationFraction
         */
        @JvmStatic
        fun ofAnimationFraction(model: AnimatableModel, animationName: String, vararg fractions: Float): ObjectAnimator =
            ofAnimationFraction(model, getAnimationByName(model, animationName), *fractions)

        /**
         * Plays the animation at the zero-based [animationIndex] through [fractions].
         *
         * @see ofAnimationFraction
         */
        @JvmStatic
        fun ofAnimationFraction(model: AnimatableModel, animationIndex: Int, vararg fractions: Float): ObjectAnimator =
            ofAnimationFraction(model, model.getAnimation(animationIndex), *fractions)

        /** Plays [animation] through [fractions] of its duration, from 0 to 1. */
        @JvmStatic
        fun ofAnimationFraction(
            model: AnimatableModel,
            animation: ModelAnimation,
            vararg fractions: Float
        ): ObjectAnimator =
            play(model, arrayOf(animation), PropertyValuesHolder.ofAnimationFraction(animation, *fractions))

        /** What every `ofAnimation…` returns: [animations] at their original speed, back to time 0 on cancel. */
        private fun play(
            model: AnimatableModel,
            animations: Array<out ModelAnimation>,
            vararg values: AndroidPropertyValuesHolder
        ): ObjectAnimator = ofPropertyValuesHolder(model, *values).apply {
            duration = animations.maxOfOrNull { it.getDurationMillis() } ?: 0L
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(animator: Animator) {
                    animations.forEach { it.setTimePosition(0f) }
                }
            })
            setAutoCancel(true)
        }

        /**
         * Plays [values] on [model]. Build them with [PropertyValuesHolder].
         *
         * The animator has no auto-cancel, and its duration is yours to set.
         */
        @JvmStatic
        fun ofPropertyValuesHolder(model: AnimatableModel, vararg values: AndroidPropertyValuesHolder): ObjectAnimator =
            ObjectAnimator.ofPropertyValuesHolder(model, *values).apply {
                interpolator = LinearInterpolator()
                repeatCount = ValueAnimator.INFINITE
            }

        private fun getAnimationByName(model: AnimatableModel, name: String): ModelAnimation =
            requireNotNull(model.getAnimation(name)) { "Animation '$name' not found in model" }
    }

    /**
     * The [android.animation.PropertyValuesHolder]s behind the animators of [ModelAnimator], in the same units.
     *
     * Pass several to [ModelAnimator.ofPropertyValuesHolder] to drive several animations from one animator:
     * lighter than an [android.animation.AnimatorSet] of one animator each. The functions that take a name look
     * the animation up in the model when the animator runs.
     *
     * [ObjectAnimator.setAutoCancel] compares the property names of two animators, in order, and there is one
     * name per animation and unit: an animator in frames never cancels one in seconds.
     */
    class PropertyValuesHolder {

        companion object {

            /** The whole [animation], from 0 to [ModelAnimation.getDuration]. */
            @JvmStatic
            fun ofAnimation(animation: ModelAnimation): AndroidPropertyValuesHolder =
                ofAnimationTime(animation, 0f, animation.getDuration())

            /** The animation called [animationName] through [times], in seconds. */
            @JvmStatic
            fun ofAnimationTime(animationName: String, vararg times: Float): AndroidPropertyValuesHolder =
                AndroidPropertyValuesHolder.ofFloat(
                    AnimationProperty(animationName, ModelAnimation.TIME_POSITION), *times
                )

            /** [animation] through [times], in seconds from 0 to [ModelAnimation.getDuration]. */
            @JvmStatic
            fun ofAnimationTime(animation: ModelAnimation, vararg times: Float): AndroidPropertyValuesHolder =
                AndroidPropertyValuesHolder.ofFloat(
                    AnimationProperty(animation.getName(), ModelAnimation.TIME_POSITION, animation), *times
                )

            /** The animation called [animationName] through [frames]. */
            @JvmStatic
            fun ofAnimationFrame(animationName: String, vararg frames: Int): AndroidPropertyValuesHolder =
                AndroidPropertyValuesHolder.ofInt(
                    AnimationProperty(animationName, ModelAnimation.FRAME_POSITION), *frames
                )

            /** [animation] through [frames], from 0 to [ModelAnimation.getFrameCount]. */
            @JvmStatic
            fun ofAnimationFrame(animation: ModelAnimation, vararg frames: Int): AndroidPropertyValuesHolder =
                AndroidPropertyValuesHolder.ofInt(
                    AnimationProperty(animation.getName(), ModelAnimation.FRAME_POSITION, animation), *frames
                )

            /** The animation called [animationName] through [fractions] of its duration. */
            @JvmStatic
            fun ofAnimationFraction(animationName: String, vararg fractions: Float): AndroidPropertyValuesHolder =
                AndroidPropertyValuesHolder.ofFloat(
                    AnimationProperty(animationName, ModelAnimation.FRACTION_POSITION), *fractions
                )

            /** [animation] through [fractions] of its duration, from 0 to 1. */
            @JvmStatic
            fun ofAnimationFraction(animation: ModelAnimation, vararg fractions: Float): AndroidPropertyValuesHolder =
                AndroidPropertyValuesHolder.ofFloat(
                    AnimationProperty(animation.getName(), ModelAnimation.FRACTION_POSITION, animation), *fractions
                )
        }

        /** [property] of one animation of the model, looked up by name when [animation] is not at hand. */
        private class AnimationProperty<T>(
            private val animationName: String,
            private val property: Property<ModelAnimation, T>,
            animation: ModelAnimation? = null
        ) : Property<AnimatableModel, T>(property.type, "animation[$animationName].${property.name}") {

            private var animation = WeakReference(animation)

            override fun set(model: AnimatableModel, value: T) = property.set(animationOf(model), value)

            override fun get(model: AnimatableModel): T = property.get(animationOf(model))

            private fun animationOf(model: AnimatableModel): ModelAnimation =
                animation.get() ?: getAnimationByName(model, animationName).also { animation = WeakReference(it) }
        }
    }
}
