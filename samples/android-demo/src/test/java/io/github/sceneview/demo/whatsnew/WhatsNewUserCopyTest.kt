package io.github.sceneview.demo.whatsnew

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/**
 * What's new speaks to the app's users. The 4.76.0 QA walkthrough showed "analytics no longer
 * record purchases" and "The unused Damaged Helmet preview images are gone (#5274, part of
 * #4951)" on screen: an engineering note and two issue numbers.
 */
@RunWith(RobolectricTestRunner::class)
class WhatsNewUserCopyTest {

    private val assets get() = RuntimeEnvironment.getApplication().assets

    private val bundledMarkdown: String
        get() = assets.open(WHATS_NEW_ASSET).bufferedReader().use { it.readText() }

    @Test
    fun `issue citations are dropped from a headline`() {
        assertEquals(
            "The unused Damaged Helmet preview images are gone",
            withoutIssueReferences("The unused Damaged Helmet preview images are gone (#5274, part of #4951)"),
        )
        assertEquals("Measure shows doors", withoutIssueReferences("Measure shows doors #4783."))
        assertEquals("Spatial answer links", withoutIssueReferences("Spatial answer links"))
    }

    @Test
    fun `a headline with a user line is reworded, a hidden one dropped, any other kept`() {
        assertEquals(
            "AR Measure and 3D Scan start again cleanly after the camera stops",
            userFacingCopy("AR Measure and 3D Scan no longer read a closed AR session"),
        )
        assertNull(userFacingCopy("The unused Damaged Helmet preview images are gone"))
        assertEquals("Measure objects (beta)", userFacingCopy("Measure objects (beta)"))
    }

    @Test
    fun `the card shows no issue number and no hidden entry`() {
        val shown = loadWhatsNew(assets).flatMap { it.highlights }.map { it.headline }
        assertTrue("the card has something to show", shown.isNotEmpty())
        shown.forEach { headline ->
            assertFalse("issue number on screen: $headline", Regex("""#\d""").containsMatchIn(headline))
        }
        val hidden = WHATS_NEW_USER_COPY.filterValues { it == null }.keys
        assertTrue("hidden entry on screen", shown.none { it in hidden })
        assertFalse(shown.any { it.contains("analytics", ignoreCase = true) })
        assertFalse(shown.any { it.contains("closed AR session") })
    }

    @Test
    fun `the gallery decode fix from 5527 appears in Whats new and the SDK audio entry stays out`() {
        val entries = parseChangelogSections(bundledMarkdown, maxReleases = Int.MAX_VALUE)
            .forDemoApp().flatMap { it.entries }.filter { it.issueNumber == 5527 }
        assertEquals(listOf("A gallery model that cannot be decoded shows the error card"), entries.map { it.text })
    }

    @Test
    fun `every user line matches a headline of the changelog`() {
        // A key that drifted from its changelog headline would silently stop applying. The whole
        // file, not the bundled part: each release pushes the oldest one out of the app.
        val headlines = parseChangelogSections(File("../../CHANGELOG.md").readText(), maxReleases = Int.MAX_VALUE)
            .flatMap { section -> section.entries }
            .mapNotNull { demoAppHeadline(it.text) }
            .map(::withoutIssueReferences)
            .toSet()
        WHATS_NEW_USER_COPY.keys.forEach { key ->
            assertTrue("no changelog headline reads \"$key\"", key in headlines)
        }
    }
}
