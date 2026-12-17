package io.github.sceneview.demo.ui.viewer

import org.junit.Assert.assertEquals
import org.junit.Test

class AnimationClipNameTest {
    @Test fun `opaque exporter clip ids become readable clip labels`() {
        assertEquals("Clip 1", humanizeAnimationClipName("Anim_0", 0))
        assertEquals("Clip 2", humanizeAnimationClipName("animation_02", 1))
        assertEquals("Clip 1", humanizeAnimationClipName("Take 001", 0))
        assertEquals("Clip 3", humanizeAnimationClipName("mixamo.com", 2))
        assertEquals("Clip 1", humanizeAnimationClipName("   ", 0))
        assertEquals("Clip 1", humanizeAnimationClipName("___", 0))
    }

    @Test fun `descriptive clip names are cleaned and title-cased`() {
        assertEquals("Wing Flap", humanizeAnimationClipName("wing_flap", 0))
        assertEquals("SecondHand", humanizeAnimationClipName("SecondHand", 0))
        assertEquals("Idle Breathe", humanizeAnimationClipName("idle-breathe", 1))
    }
}
