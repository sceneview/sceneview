package io.github.sceneview.demo.demos

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.demos.internal.RerunStoredSession
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RerunFileDeliveryTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun sharedScanUsesTheActiveReceiverAndNavigatesOnlyWhenAbsent() {
        var active by mutableStateOf(true)
        val received = mutableListOf<Uri>()
        var navigations = 0
        compose.setContent {
            if (active) {
                rememberRerunFilePicker(importFile = { uri, done ->
                    received += uri
                    done()
                }, onShared = {})
            }
        }

        val first = Uri.parse("content://scans/room.svscan")
        val second = Uri.parse("content://scans/garden.rrd")
        compose.runOnIdle { RerunInbox.post(compose.activity, first) { navigations++ } }
        compose.runOnIdle {
            assertEquals(listOf(first), received)
            assertEquals(0, navigations)
            active = false
        }
        compose.runOnIdle {
            RerunInbox.post(compose.activity, second) {
                navigations++
                active = true
            }
        }
        compose.runOnIdle {
            assertEquals(1, navigations)
            assertEquals(listOf(first, second), received)
        }
    }

    @Test
    fun anUnclaimedScanReopensTheDemoWhenItsReceiverLeaves() {
        val uri = Uri.parse("content://scans/room.svscan")
        var navigations = 0
        compose.setContent {}
        compose.runOnIdle {
            val unregister = RerunInbox.register(compose.activity)
            RerunInbox.post(compose.activity, uri) { navigations++ }
            assertEquals(0, navigations)

            unregister()
            assertEquals(1, navigations)

            val delivery = requireNotNull(DemoSettings.rerunInbox)
            assertEquals(uri, delivery.uri)
            val unregisterReplacement = RerunInbox.register(compose.activity)
            assertTrue(RerunInbox.claim(delivery, compose.activity))
            RerunInbox.read(delivery)
            unregisterReplacement()
            assertEquals(1, navigations)
        }
    }

    @Test
    fun aScanScreenInAnotherActivityCannotInterceptTheShare() {
        val other = Robolectric.buildActivity(Activity::class.java).get()
        var navigated by mutableStateOf(false)
        val recipients = mutableListOf<Activity>()
        compose.setContent {
            CompositionLocalProvider(LocalActivity provides other) {
                rememberRerunFilePicker(importFile = { _, done ->
                    recipients += other
                    done()
                }, onShared = {})
            }
            if (navigated) {
                rememberRerunFilePicker(importFile = { _, done ->
                    recipients += compose.activity
                    done()
                }, onShared = {})
            }
        }

        compose.runOnIdle {
            RerunInbox.post(compose.activity, Uri.parse("content://scans/room.svscan")) { navigated = true }
        }
        compose.runOnIdle { assertEquals(listOf(compose.activity), recipients) }
    }

    @Test
    fun dismissingASecondPickerStillReportsTheFirstImportFailure() {
        val file = CompletableDeferred<Result<RerunStoredSession>>()
        val failure = IllegalArgumentException("Invalid scan")
        val reported = mutableListOf<Throwable?>()
        lateinit var pickFile: () -> Unit
        lateinit var opens: RerunLandingOpens
        compose.setContent {
            val scope = rememberCoroutineScope()
            opens = remember { RerunLandingOpens(scope) { RerunScreen.Landing } }
            pickFile = rememberRerunFilePicker(importFile = { _, done ->
                opens.importFile(
                    read = { file.await() },
                    done = done,
                    refresh = {},
                    onFailure = { reported += it },
                    onOpened = { reported += null },
                )
            }, onShared = {})
        }

        fun pick(result: Int, data: Intent?) {
            pickFile()
            val activity = shadowOf(compose.activity)
            val picker = activity.nextStartedActivityForResult.intent
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.action)
            activity.receiveResult(picker, result, data)
        }
        compose.runOnIdle {
            pick(Activity.RESULT_OK, Intent().setData(Uri.parse("content://scans/first.svscan")))
        }
        compose.runOnIdle {
            assertTrue(opens.openingFile)
            pick(Activity.RESULT_CANCELED, null)
            file.complete(Result.failure(failure))
        }
        compose.runOnIdle { assertEquals(listOf(failure), reported) }
    }
}
