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
import org.junit.Assert.assertNotSame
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [AudioSourceTest.AudioAssets::class])
class AudioSourceTest {
    @Implements(AssetManager::class)
    class AudioAssets : ShadowArscAssetManager14() {
        @Implementation
        fun openFd(path: String): AssetFileDescriptor {
            if (path == "missing.wav") throw FileNotFoundException(path)
            if (path == "slow.wav") {
                started.countDown()
                check(resume.await(5, TimeUnit.SECONDS))
            }
            val file = File.createTempFile("clip", ".wav").apply { writeBytes(ByteArray(8)) }
            return AssetFileDescriptor(
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), 0, file.length()
            ).also { file.delete() }
        }

        companion object {
            val started = CountDownLatch(1)
            val resume = CountDownLatch(1)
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
    fun `returning to the first path mid-load never republishes its old source`() = runTest {
        var path by mutableStateOf("first.wav")
        var source: AudioSource? = null
        val composition = HeadlessComposition(this) {
            CompositionLocalProvider(LocalContext provides RuntimeEnvironment.getApplication()) {
                source = rememberAudioSource(path)
            }
        }
        try {
            composition.settleUntil { composition.frame(); source != null }
            val first = checkNotNull(source)
            path = "slow.wav"
            composition.frame()
            assertTrue(AudioAssets.started.await(5, TimeUnit.SECONDS))
            assertNull(source)
            path = "first.wav"
            composition.frame()
            assertNull(source)
            AudioAssets.resume.countDown()
            composition.settleUntil { composition.frame(); source != null }
            assertNotSame(first, checkNotNull(source))
        } finally {
            AudioAssets.resume.countDown()
            composition.dispose()
        }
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
