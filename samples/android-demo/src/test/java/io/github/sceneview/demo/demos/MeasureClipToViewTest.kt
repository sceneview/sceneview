package io.github.sceneview.demo.demos

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A length pill sits on the part of its line the screen shows. */
class MeasureClipToViewTest {
    @Test fun `a line inside the view is kept whole`() {
        val (a, b) = measureClipToView(Offset(10f, 10f), Offset(90f, 50f), 100f, 100f)!!
        assertEquals(Offset(10f, 10f), a)
        assertEquals(Offset(90f, 50f), b)
    }

    @Test fun `a line running off the left edge is cut at it`() {
        val (a, b) = measureClipToView(Offset(-100f, 50f), Offset(50f, 50f), 100f, 100f)!!
        assertEquals(0f, a.x, 1e-4f)
        assertEquals(50f, b.x, 1e-4f)
    }

    @Test fun `a line wholly off screen has no visible part`() {
        assertNull(measureClipToView(Offset(-100f, -10f), Offset(-20f, -50f), 100f, 100f))
    }
}
