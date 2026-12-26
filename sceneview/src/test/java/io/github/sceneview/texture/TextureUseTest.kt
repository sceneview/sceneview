package io.github.sceneview.texture

import com.google.android.filament.Texture
import io.github.sceneview.node.FilamentWithoutJni
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class TextureUseTest {
    @Test
    fun `a failing block releases the texture and propagates the failure`() {
        val engine = FilamentWithoutJni.engine()
        val texture = Texture::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(1L)
        val failure = IllegalArgumentException()
        assertSame(failure, assertThrows(IllegalArgumentException::class.java) {
            texture.use(engine) { throw failure }
        })
        assertThrows(IllegalStateException::class.java) { texture.nativeObject }
    }
}
