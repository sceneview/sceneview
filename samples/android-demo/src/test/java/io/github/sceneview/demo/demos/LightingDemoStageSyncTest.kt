package io.github.sceneview.demo.demos

import io.github.sceneview.SceneStage
import io.github.sceneview.demo.demos.internal.CommittedLightingStage
import io.github.sceneview.demo.demos.internal.LightingStage
import io.github.sceneview.demo.demos.internal.resolveCommittedLightingStage
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Verifies atomic stage transitions in [LightingDemo]: skybox, IBL, lights, shadow, backdrop and
 * status pill switch together only when the requested HDR is actually presented.
 */
class LightingDemoStageSyncTest {

    private val studio = LightingStage.defaultEnvironment
    private val sunsetFile = LightingStage.skyEnvironmentFor(16.5f).file
    private val nightFile = LightingStage.skyEnvironmentFor(22f).file

    @Test
    fun `switching rigs holds the previous complete stage until the target HDR is presented`() {
        val initialImage = CommittedLightingStage(
            rig = LightingRig.Image,
            environmentOption = studio,
            environmentFile = studio.file,
            hour = 16.5f,
            showSky = false,
        )

        // User taps Sun while studio_2k.hdr is still presented: stage stays 100 % Image.
        val waitingForSun = resolveCommittedLightingStage(
            previous = initialImage,
            wantedRig = LightingRig.Sun,
            wantedEnvironmentOption = studio,
            wantedEnvironmentFile = sunsetFile,
            wantedHour = 16.5f,
            wantedShowSky = false,
            presentedFile = studio.file,
        )
        assertEquals(initialImage, waitingForSun)
        assertEquals(SceneStage.Studio, waitingForSun.sceneStage(fogEnabled = false))

        // The exact frame sunset HDR lands: rig, sky file and hour commit atomically together.
        val committedSun = resolveCommittedLightingStage(
            previous = waitingForSun,
            wantedRig = LightingRig.Sun,
            wantedEnvironmentOption = studio,
            wantedEnvironmentFile = sunsetFile,
            wantedHour = 16.5f,
            wantedShowSky = false,
            presentedFile = sunsetFile,
        )
        assertEquals(LightingRig.Sun, committedSun.rig)
        assertEquals(sunsetFile, committedSun.environmentFile)
        assertEquals(16.5f, committedSun.hour, 0f)

        // User taps Image while sunset HDR is still presented for 1 frame: stage stays 100 % Sun
        // instead of painting orange sunset IBL onto the light Image backdrop.
        val waitingForImage = resolveCommittedLightingStage(
            previous = committedSun,
            wantedRig = LightingRig.Image,
            wantedEnvironmentOption = studio,
            wantedEnvironmentFile = studio.file,
            wantedHour = 16.5f,
            wantedShowSky = false,
            presentedFile = sunsetFile,
        )
        assertEquals(committedSun, waitingForImage)
        assertEquals(SceneStage(groundShadow = false), waitingForImage.sceneStage(fogEnabled = false))

        // The frame studio HDR is presented again: Image commits atomically.
        val backToImage = resolveCommittedLightingStage(
            previous = waitingForImage,
            wantedRig = LightingRig.Image,
            wantedEnvironmentOption = studio,
            wantedEnvironmentFile = studio.file,
            wantedHour = 16.5f,
            wantedShowSky = false,
            presentedFile = studio.file,
        )
        assertEquals(LightingRig.Image, backToImage.rig)
        assertEquals(studio.file, backToImage.environmentFile)
    }

    @Test
    fun `fog and directional lights each supply their own ground`() {
        val image = CommittedLightingStage(LightingRig.Image, studio, studio.file, 16.5f, showSky = true)
        val ownGround = SceneStage(groundShadow = false)
        assertEquals(SceneStage.Studio, image.sceneStage(fogEnabled = false))
        assertEquals(ownGround, image.copy(rig = LightingRig.Studio).sceneStage(fogEnabled = false))
        for (rig in LightingRig.entries) {
            assertEquals(ownGround, image.copy(rig = rig).sceneStage(fogEnabled = true))
        }
    }

    @Test
    fun `dragging time of day across a sky boundary waits for the new sky before updating the stage`() {
        val goldenHour = CommittedLightingStage(
            rig = LightingRig.Sun,
            environmentOption = studio,
            environmentFile = sunsetFile,
            hour = 16.5f,
            showSky = false,
        )

        // Within the same sky bucket (16.5 h -> 17.5 h): updates immediately.
        val laterGolden = resolveCommittedLightingStage(
            previous = goldenHour,
            wantedRig = LightingRig.Sun,
            wantedEnvironmentOption = studio,
            wantedEnvironmentFile = sunsetFile,
            wantedHour = 17.5f,
            wantedShowSky = false,
            presentedFile = sunsetFile,
        )
        assertEquals(17.5f, laterGolden.hour, 0f)

        // Crossing into Night (22.0 h) while sunset HDR is still presented: keeps 17.5 h so label
        // and sky never disagree.
        val waitingForNight = resolveCommittedLightingStage(
            previous = laterGolden,
            wantedRig = LightingRig.Sun,
            wantedEnvironmentOption = studio,
            wantedEnvironmentFile = nightFile,
            wantedHour = 22f,
            wantedShowSky = false,
            presentedFile = sunsetFile,
        )
        assertEquals(laterGolden, waitingForNight)

        // Once starry night HDR lands: hour and sky file switch together.
        val committedNight = resolveCommittedLightingStage(
            previous = waitingForNight,
            wantedRig = LightingRig.Sun,
            wantedEnvironmentOption = studio,
            wantedEnvironmentFile = nightFile,
            wantedHour = 22f,
            wantedShowSky = false,
            presentedFile = nightFile,
        )
        assertEquals(22f, committedNight.hour, 0f)
        assertEquals(nightFile, committedNight.environmentFile)
    }
}
