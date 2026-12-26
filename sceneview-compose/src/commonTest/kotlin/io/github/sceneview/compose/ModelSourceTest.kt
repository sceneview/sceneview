package io.github.sceneview.compose

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The scheme restriction on [ModelSource.Url] lives in `commonMain` rather than in each
 * platform's downloader, so an app that forwards a user-supplied string gets the same
 * refusal everywhere. These tests are what keeps it there: an implementation that only
 * validated inside the Android fetcher would still pass a `file://` through on iOS.
 */
class ModelSourceTest {

    @Test
    fun url_accepts_http_and_https() {
        assertEquals("http://example.com/m.glb", ModelSource.Url("http://example.com/m.glb").url)
        assertEquals("https://example.com/m.glb", ModelSource.Url("https://example.com/m.glb").url)
    }

    @Test
    fun url_accepts_any_case_of_scheme() {
        ModelSource.Url("HTTPS://example.com/m.glb")
        ModelSource.Url("Http://example.com/m.glb")
    }

    @Test
    fun url_rejects_everything_that_is_not_an_absolute_http_url() {
        listOf(
            // From a forwarded deep link, this would turn a model URL into a local-file read.
            "file:///etc/passwd",
            "ftp://example.com/m.glb",
            "jar:file:///a.jar!/m.glb",
            "content://media/external/file/1",
            "javascript:alert(1)",
            "models/m.glb",
            "//example.com/m.glb",
            "",
            // Merely contains http: the check is anchored.
            "file:///x#http://a.com/",
            // No authority.
            "http://",
        ).forEach { candidate ->
            assertFailsWith<IllegalArgumentException>("should have rejected '$candidate'") {
                ModelSource.Url(candidate)
            }
        }
    }

    // ── Bytes equality ──────────────────────────────────────────────────────
    // `ModelSource` is a recomposition key, so `Bytes` must compare by content:
    // the default data-class identity comparison would reload the model on every
    // recomposition even when the bytes never changed.

    @Test
    fun bytes_compares_by_content_not_identity() {
        val a = ModelSource.Bytes(byteArrayOf(1, 2, 3))
        val b = ModelSource.Bytes(byteArrayOf(1, 2, 3))
        assertTrue(a == b)
        assertEquals(a.hashCode(), b.hashCode())
    }

    @Test
    fun bytes_with_different_content_are_not_equal() {
        assertFalse(ModelSource.Bytes(byteArrayOf(1, 2, 3)) == ModelSource.Bytes(byteArrayOf(1, 2, 4)))
    }

    // ── Asset is bundled-only ───────────────────────────────────────────────
    // Android's loader dispatches on the URI scheme: unchecked, `content://` would read a private
    // ContentProvider under the app's uid, and `https://` would skip the caps `Url` applies.

    @Test
    fun asset_accepts_a_relative_bundled_path() {
        assertEquals("models/car.glb", ModelSource.Asset("models/car.glb").path)
    }

    @Test
    fun asset_rejects_every_uri() {
        listOf(
            "content://com.victim.fileprovider/prefs/auth.xml",
            "file:///etc/passwd",
            "https://attacker.example/50GB.bin",
            "android.resource://com.victim/12345678",
        ).forEach { uri ->
            assertFailsWith<IllegalArgumentException>("should have rejected '$uri'") {
                ModelSource.Asset(uri)
            }
        }
    }

    // A colon deeper in the path is not a scheme — the regex is anchored, so a file
    // legitimately named with one still loads. This is the over-rejection guard: a check
    // that also refuses valid paths gets deleted by the next person in a hurry.
    @Test
    fun asset_allows_a_colon_that_is_not_a_leading_scheme() {
        assertEquals("models/car:red.glb", ModelSource.Asset("models/car:red.glb").path)
    }
}
