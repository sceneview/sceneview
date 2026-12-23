package io.github.sceneview.gesture

import android.animation.ValueAnimator
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
// Before and after ValueAnimator.areAnimatorsEnabled (API 26), on levels other tests already load.
@Config(sdk = [24, 36])
class CameraAnimationsEnabledTest {
    @Test fun respectsSystemDurationScale() {
        val setScale = ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType)
        try {
            setScale.invoke(null, 0f)
            assertFalse(cameraAnimationsEnabled())
            setScale.invoke(null, 0.5f)
            assertTrue(cameraAnimationsEnabled())
        } finally {
            setScale.invoke(null, 1f)
        }
    }
}
