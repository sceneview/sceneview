package io.github.sceneview.demo

import io.github.sceneview.AdaptiveSavings
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.RenderQuality
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalSceneViewApi::class)
class DemoQualityTest {

    @After
    fun tearDown() {
        DemoSettings.qaMode = false
        DemoSettings.qaCleanHomeFrame = false
        DemoSettings.qaQuality = null
    }

    @Test
    fun `the app adapts, and a capture never does`() {
        assertEquals(RenderQuality.Adaptive, DemoSettings.quality.renderQuality)
        DemoSettings.qaMode = true
        assertEquals(RenderQuality.Default, DemoSettings.quality.renderQuality)
        DemoSettings.qaMode = false
        DemoSettings.qaCleanHomeFrame = true
        assertEquals(RenderQuality.Default, DemoSettings.quality.renderQuality)
    }

    @Test
    fun `a trial has the last word`() {
        DemoSettings.qaMode = true
        DemoSettings.qaQuality = DemoQuality.parse("67")
        assertEquals(RenderQuality.Adaptive, DemoSettings.quality.renderQuality)
    }

    @Test
    fun `each saving can be asked for alone or with others`() {
        assertEquals(DemoQuality(RenderQuality.Default), DemoQuality.parse("default"))
        assertEquals(DemoQuality(RenderQuality.Adaptive), DemoQuality.parse("adaptive"))
        assertEquals(AdaptiveSavings(resolutionScale = 0.67f), DemoQuality.parse("67")?.savings)
        assertEquals(AdaptiveSavings(hardShadows = true), DemoQuality.parse("shadows")?.savings)
        assertEquals(AdaptiveSavings(noAmbientOcclusion = true), DemoQuality.parse("ssao")?.savings)
        assertEquals(
            AdaptiveSavings(resolutionScale = 0.5f, hardShadows = true, noAmbientOcclusion = true),
            DemoQuality.parse("50+shadows+ssao")?.savings,
        )
    }

    @Test
    fun `an unknown trial is ignored`() {
        for (spec in listOf(null, "", "fast", "67+fast", "0", "400")) assertNull(spec, DemoQuality.parse(spec))
    }
}
