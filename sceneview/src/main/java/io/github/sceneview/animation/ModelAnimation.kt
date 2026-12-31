package io.github.sceneview.animation

import android.animation.PropertyValuesHolder as AndroidPropertyValuesHolder
import android.util.FloatProperty
import android.util.IntProperty
import android.util.Property

/**
 * One animation of an [AnimatableModel], such as the walk cycle of a character: keyframe tracks that move
 * nodes, bones and morph targets together.
 *
 * [AnimatableModel.animate] plays it. [ModelAnimator] plays part of it, or several at once.
 */
class ModelAnimation(
    private val model: AnimatableModel,
    name: String,
    private val index: Int,
    private val duration: Float,
    private val frameRate: Int
) {

    private val name = name.ifEmpty { index.toString() }
    private var timePosition = 0f
    private var isDirty = false

    /** Zero-based index of this animation in its [AnimatableModel]. */
    fun geIndex(): Int = index

    /**
     * The name exported with the model, usually the action name in the 3D creation software, or the index
     * when it has none.
     */
    fun getName(): String = name

    /** Duration in seconds. */
    fun getDuration(): Float = duration

    /** Duration in milliseconds. */
    fun getDurationMillis(): Long = secondsToMillis(getDuration())

    /** Frames per second of the original timeline. Converts frame numbers to times. */
    fun getFrameRate(): Int = frameRate

    /** Number of frames in [getDuration]. */
    fun getFrameCount(): Int = timeToFrame(getDuration(), getFrameRate())

    /** Current position in seconds, from 0 to [getDuration]. */
    fun getTimePosition(): Float = timePosition

    /** Moves the animation to [timePosition], in seconds from 0 to [getDuration], and updates the model. */
    fun setTimePosition(timePosition: Float) {
        this.timePosition = timePosition
        setDirty(true)
    }

    /** Current position as a frame number, from 0 to [getFrameCount]. */
    fun getFramePosition(): Int = getFrameAtTime(getTimePosition())

    /** Moves the animation to [frameNumber], from 0 to [getFrameCount], and updates the model. */
    fun setFramePosition(frameNumber: Int) = setTimePosition(getTimeAtFrame(frameNumber))

    /** Current position as a fraction of the duration, from 0 to 1. */
    fun getFractionPosition(): Float = getFractionAtTime(getTimePosition())

    /** Moves the animation to [fractionPosition] of its duration, from 0 to 1, and updates the model. */
    fun setFractionPosition(fractionPosition: Float) = setTimePosition(getTimeAtFraction(fractionPosition))

    /** Whether the position changed since the model last applied it. */
    fun isDirty(): Boolean = isDirty

    /** Marks the position as changed and notifies the model ([AnimatableModel.applyAnimationChange]), or as applied. */
    fun setDirty(isDirty: Boolean) {
        this.isDirty = isDirty
        if (isDirty) model.onModelAnimationChanged(this)
    }

    /** Time of [frame] in seconds. */
    fun getTimeAtFrame(frame: Int): Float = frameToTime(frame, getFrameRate())

    /** Frame shown at [time], in seconds. */
    fun getFrameAtTime(time: Float): Int = timeToFrame(time, getFrameRate())

    /** Time in seconds at [fraction] of the duration, from 0 to 1. */
    fun getTimeAtFraction(fraction: Float): Float = fractionToTime(fraction, getDuration())

    /** Fraction of the duration, from 0 to 1, at [time] in seconds. */
    fun getFractionAtTime(time: Float): Float = timeToFraction(time, getDuration())

    companion object {

        /** Time in seconds of [frame] at [frameRate] frames per second. */
        @JvmStatic
        fun frameToTime(frame: Int, frameRate: Int): Float = frame.toFloat() / frameRate.toFloat()

        /** Frame shown at [time], in seconds, at [frameRate] frames per second. */
        @JvmStatic
        fun timeToFrame(time: Float, frameRate: Int): Int = (time * frameRate).toInt()

        /** Time at [fraction], from 0 to 1, of [duration], in the same unit. */
        @JvmStatic
        fun fractionToTime(fraction: Float, duration: Float): Float = fraction * duration

        /** Fraction, from 0 to 1, of [duration] at [time], in the same unit. */
        @JvmStatic
        fun timeToFraction(time: Float, duration: Float): Float = time / duration

        /** [time] in seconds, converted to milliseconds. */
        @JvmStatic
        fun secondsToMillis(time: Float): Long = (time * 1000f).toLong()

        /** [getTimePosition] and [setTimePosition] as an animatable property. */
        @JvmField
        val TIME_POSITION: FloatProperty<ModelAnimation> = object : FloatProperty<ModelAnimation>("timePosition") {
            override fun get(animation: ModelAnimation): Float = animation.getTimePosition()
            override fun setValue(animation: ModelAnimation, value: Float) = animation.setTimePosition(value)
        }

        /** [getFramePosition] and [setFramePosition] as an animatable property. */
        @JvmField
        val FRAME_POSITION: Property<ModelAnimation, Int> = object : IntProperty<ModelAnimation>("framePosition") {
            override fun get(animation: ModelAnimation): Int = animation.getFramePosition()
            override fun setValue(animation: ModelAnimation, value: Int) = animation.setFramePosition(value)
        }

        /** [getFractionPosition] and [setFractionPosition] as an animatable property. */
        @JvmField
        val FRACTION_POSITION: Property<ModelAnimation, Float> = object : FloatProperty<ModelAnimation>("fractionPosition") {
            override fun get(animation: ModelAnimation): Float = animation.getFractionPosition()
            override fun setValue(animation: ModelAnimation, value: Float) = animation.setFractionPosition(value)
        }
    }

    /**
     * The [android.animation.PropertyValuesHolder]s of an [android.animation.ObjectAnimator] whose target is a
     * [ModelAnimation]. To target an [AnimatableModel], use those of [ModelAnimator.PropertyValuesHolder].
     *
     * [android.animation.ObjectAnimator.setAutoCancel] compares property names, and each unit has its own: an
     * [ofFrame] or [ofFraction] animator never cancels an [ofTime] one.
     */
    class PropertyValuesHolder {

        companion object {

            /** Animates through [times], in seconds from 0 to [ModelAnimation.getDuration]. */
            @JvmStatic
            fun ofTime(vararg times: Float): AndroidPropertyValuesHolder =
                AndroidPropertyValuesHolder.ofFloat(TIME_POSITION, *times)

            /** Animates through [frames], from 0 to [ModelAnimation.getFrameCount]. */
            @JvmStatic
            fun ofFrame(vararg frames: Int): AndroidPropertyValuesHolder =
                AndroidPropertyValuesHolder.ofInt(FRAME_POSITION, *frames)

            /** Animates through [fractions] of the duration, from 0 to 1. */
            @JvmStatic
            fun ofFraction(vararg fractions: Float): AndroidPropertyValuesHolder =
                AndroidPropertyValuesHolder.ofFloat(FRACTION_POSITION, *fractions)
        }
    }
}
