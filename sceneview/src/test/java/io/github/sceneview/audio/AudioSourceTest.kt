package io.github.sceneview.audio

import android.content.res.AssetFileDescriptor
import android.content.res.AssetManager
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.sceneview.testing.HeadlessComposition
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowArscAssetManager14
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.io.FileNotFoundException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [AudioSourceTest.AudioAssets::class])
class AudioSourceTest {
    @Implements(AssetManager::class)
    class AudioAssets : ShadowArscAssetManager14() {
        @Implementation
        fun openFd(path: String): AssetFileDescriptor {
            if (path == "missing.wav") throw FileNotFoundException(path)
            val file = File.createTempFile("clip", ".wav").apply { writeBytes(ByteArray(8)) }
            return AssetFileDescriptor(
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), 0, file.length()
            ).also { file.delete() }
        }
    }

    @Test
    fun `a missing asset stays null once the probe finishes`() = runTest {
        var source: AudioSource? = null
        val composition = HeadlessComposition(this) {
            CompositionLocalProvider(LocalContext provides RuntimeEnvironment.getApplication()) {
                source = rememberAudioSource("missing.wav")
            }
        }
        fun failed() = ShadowLog.getLogsForTag(TAG).any { "Failed to load audio source missing.wav" in it.msg }
        composition.settleUntil {
            composition.frame()
            source != null || failed()
        }
        assertTrue(source != null || failed())
        assertNull(source)
        composition.dispose()
    }

    @Test
    fun `changing paths clears the previous source immediately`() = runTest {
        var path by mutableStateOf("first.wav")
        var source: AudioSource? = null
        val composition = HeadlessComposition(this) {
            CompositionLocalProvider(LocalContext provides RuntimeEnvironment.getApplication()) {
                source = rememberAudioSource(path)
            }
        }
        composition.settleUntil { composition.frame(); source != null }
        assertNotNull(source)
        path = "next.wav"
        composition.frame()
        assertNull(source)
        composition.dispose()
    }
}
