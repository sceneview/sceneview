package io.github.sceneview.demo

import android.content.Intent
import io.github.sceneview.AdaptiveSavings
import io.github.sceneview.ExperimentalSceneViewApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalSceneViewApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DemoQualityTest {
    @Test
    fun qualityTrialRequiresAnExplicitDebugExtraOnEachLaunch() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        activity.applyLaunchExtras(Intent().putExtra("quality", "adaptive"))
        assertEquals(if (BuildConfig.DEBUG) DemoQuality.Adaptive else null, DemoSettings.qaQuality)
        activity.applyLaunchExtras(Intent())
        assertNull(DemoSettings.qaQuality)
    }

    @Test
    fun debugComparisonsCanIsolateOrCombineSettings() {
        assertEquals(DemoQuality.Default, DemoQuality.parse("default"))
        assertEquals(DemoQuality.Adaptive, DemoQuality.parse("adaptive"))
        assertEquals(AdaptiveSavings(hardShadows = true), DemoQuality.parse("shadows")?.savings)
        assertEquals(AdaptiveSavings(noAmbientOcclusion = true), DemoQuality.parse("ssao")?.savings)
        assertEquals(AdaptiveSavings(noAntiAliasing = true), DemoQuality.parse("aa")?.savings)
        assertEquals(AdaptiveSavings(0.67f), DemoQuality.parse("67")?.savings)
        assertEquals(AdaptiveSavings(0.5f, true, true, true), DemoQuality.parse("50+shadows+ssao+aa")?.savings)
        for (spec in listOf(null, "", "fast", "67+fast", "0", "400")) assertNull(DemoQuality.parse(spec))
    }
}
