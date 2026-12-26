package io.github.sceneview.demo.demos

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.sceneview.demo.R
import io.github.sceneview.demo.mainActivityComponent
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The landing example replays the bundled room, not a model result. */
@RunWith(AndroidJUnit4::class)
class ScanExampleResultTest {
    private lateinit var device: UiDevice

    @Before
    fun setUp() {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.wakeUp()
        device.executeShellCommand("wm dismiss-keyguard")
        device.executeShellCommand("cmd uimode night no")
    }

    @After
    fun tearDown() {
        device.executeShellCommand("cmd uimode night auto")
    }

    @Test
    fun theExampleOpensTheBundledRoomReplay() {
        device.executeShellCommand(
            "am start -n $mainActivityComponent -f 0x14008000 --es demo ar-rerun --es telemetry_consent denied",
        )
        val example = device.wait(Until.findObject(By.text(SEE_AN_EXAMPLE)), OPEN_TIMEOUT_MS)
        assertNotNull("3D Scan never offered its example", example)
        example.click()
        assertNotNull(
            "the room replay has no video strip",
            device.wait(Until.findObject(By.desc("Session timeline")), OPEN_TIMEOUT_MS),
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val coverageLabel = context.getString(R.string.scan_coverage_label, "{area}").substringBefore("{area}")
        assertNotNull(
            "the room replay has no mini-map",
            device.wait(Until.findObject(By.descStartsWith(coverageLabel)), OPEN_TIMEOUT_MS),
        )
        assertFalse("the example opened a model result", device.hasObject(By.text(VIDEO)))
        assertFalse("the example opened a layer picker", device.hasObject(By.text(MODEL)))
        assertTrue("no screenshot", device.takeScreenshot(File(context.cacheDir, "scan-example-room-replay.png")))
        device.pressBack()
        assertNotNull(
            "Back from the room replay did not return to the landing",
            device.wait(Until.findObject(By.text(SEE_AN_EXAMPLE)), OPEN_TIMEOUT_MS),
        )
    }

    private companion object {
        const val SEE_AN_EXAMPLE = "See an example"
        const val VIDEO = "Video"
        const val MODEL = "Model"
        const val OPEN_TIMEOUT_MS = 30_000L
    }
}
