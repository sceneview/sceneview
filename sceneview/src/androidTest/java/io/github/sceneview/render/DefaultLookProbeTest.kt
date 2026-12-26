package io.github.sceneview.render

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/** TEMPORARY — not for merge. Says what a composed SceneView presents on this emulator. */
@RunWith(AndroidJUnit4::class)
class DefaultLookProbeTest {

    @Test
    fun timeline() {
        val report = StringBuilder()
        StageScreen.shell("logcat -c")
        StageScreen(dark = false).use { screen ->
            for (case in listOf("none-empty", "none-cube", "studio-cube")) {
                val frames = AtomicInteger()
                val loaded = AtomicInteger()
                screen.show {
                    Box(Modifier.fillMaxSize().background(Color(0xFFCFE3F5))) {
                        SceneView(
                            Modifier.fillMaxSize(),
                            onFrame = { frames.incrementAndGet() },
                            stage = if (case.startsWith("none")) SceneStage.None else SceneStage.Studio,
                        ) {
                            if (case.endsWith("cube")) {
                                rememberModelInstance(modelLoader, "unit_cube_1m.glb")?.let { instance ->
                                    LaunchedEffect(instance) { loaded.set(frames.get() + 1) }
                                    ModelNode(modelInstance = instance)
                                }
                            }
                        }
                    }
                }
                report.append("\n$case:")
                for (second in 1..40) {
                    Thread.sleep(1_000)
                    if (second % 4 == 0) report.append(" ${second}s f=${frames.get()} l=${loaded.get()}")
                }
                val image = screen.capture()
                GoldenImageComparator().saveToDisk(image, "probe_$case")
                val centre = image.getPixel(image.width / 2, image.height / 2)
                val corner = image.getPixel(image.width / 20, image.height / 20)
                report.append(" centre=#${Integer.toHexString(centre)} corner=#${Integer.toHexString(corner)}")
            }
        }
        val log = StageScreen.shell("logcat -d -v brief *:W")
            .lineSequence()
            .filter { line ->
                listOf("ilament", "SceneView", "sceneview", "AndroidRuntime", "EGL", "OpenGL", "FATAL", "Exception")
                    .any { it in line }
            }
            .toList()
        fail("PROBE$report\nLOG (${log.size} lines)\n" + log.takeLast(60).joinToString("\n") { it.take(220) })
    }
}
