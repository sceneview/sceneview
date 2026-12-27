package io.github.sceneview.ar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every `SurfaceTexture` Filament reads is created by `detachedSurfaceTexture()`. Anywhere else,
 * `SurfaceTexture(0)` followed by `detachFromGLContext()` puts a GL call back on the main thread,
 * next to Filament's backend thread, and the Android Emulator crashes on it now and then (#6171).
 * That is far too rare for a running test to see, so the sources of both libraries are read.
 */
class SurfaceTextureCreationContractTest {
    private val helper = "DetachedSurfaceTexture.kt"
    private val detachedByHand = Regex("""\bSurfaceTexture\(\s*0\s*\)|\bdetachFromGLContext\b""")

    @Test
    fun `no surface texture is created attached, then detached, outside the helper`() {
        val sources = listOf("../sceneview/src/main/java", "src/main/java").flatMap { root ->
            File(root).walk().filter { it.extension == "kt" || it.extension == "java" }
        }
        assertTrue(
            "both libraries are read",
            sources.any { it.name == helper } && sources.any { it.name == "ARFallbackCameraFeed.kt" },
        )

        val offenders = sources.filter { it.name != helper }.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                "${file.name}:${index + 1} ${line.trim()}".takeIf { detachedByHand.containsMatchIn(line) }
            }
        }

        assertEquals("use detachedSurfaceTexture()", emptyList<String>(), offenders)
    }
}
