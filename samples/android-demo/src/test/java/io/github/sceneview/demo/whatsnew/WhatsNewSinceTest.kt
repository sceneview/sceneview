package io.github.sceneview.demo.whatsnew

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM tests for the "since you last tested" rule — the part of the feature
 * that decides what a given install has and has not been shown.
 *
 * The cases below are the ones that would silently make the surface useless
 * rather than obviously broken: an install that skipped several releases seeing
 * only the newest, and the far more frequent one — between two releases, every
 * build re-presenting the whole pending backlog because nothing tracks entries
 * individually.
 */
class WhatsNewSinceTest {

    private val changelog = """
        # Changelog

        ## Unreleased

        ### Fixed

        - **Pending fix A ([#100](https://github.com/sceneview/sceneview/issues/100)).** Prose.
        - **Pending fix B.** Prose.

        ## v4.31.0 — 2026-08-17 — Latest

        ### Added

        - **Shipped in 4.31.** Prose.

        ## v4.30.0 — 2026-08-12 — Older

        ### Fixed

        - **Shipped in 4.30.** Prose.

        ## v4.29.0 — 2026-08-01 — Oldest

        ### Changed

        - **Shipped in 4.29.** Prose.
    """.trimIndent()

    private fun sections() = parseChangelogSections(changelog, maxReleases = 10)

    @Test
    fun `a first launch has no unseen entries to badge`() {
        assertTrue(unseenSections(sections(), seen = null).isEmpty())
    }

    @Test
    fun `opening acknowledges the badge while its saved entry ids keep the sheet content`() {
        val all = sections()
        val before = WhatsNewSeen(300, "4.29.0", emptySet())
        val shown = unseenSections(all, before)
        val ids = shown.flatMap { it.entries }.map { it.id }.toSet()
        val after = WhatsNewSeen(320, "4.31.0", unreleasedEntryIds(all))
        assertTrue("the badge is cleared", unseenSections(all, after).isEmpty())
        assertEquals("back from a demo restores the opened list", shown, whatsNewSheetSections(all, ids))
    }

    @Test
    fun `restoring the opened list drops unknown ids and duplicate entries`() {
        val all = sections()
        val shown = all.first()
        val ids = shown.entries.map { it.id }.toSet() + "unknown"
        assertEquals(listOf(shown), whatsNewSheetSections(all + all, ids))
    }

    @Test
    fun `unreleased fragments parse as a version-less section`() {
        val unreleased = sections().first()
        assertTrue("the unreleased block must lead the list", unreleased.isUnreleased)
        assertEquals(2, unreleased.entries.size)
        assertEquals("Pending fix A", unreleased.entries.first().text)
    }

    @Test
    fun `released sections still parse newest-first`() {
        val versions = sections().filterNot { it.isUnreleased }.map { it.version }
        assertEquals(listOf("4.31.0", "4.30.0", "4.29.0"), versions)
    }

    @Test
    fun `skipping three releases shows all three, not just the newest`() {
        val seen = WhatsNewSeen(300, "4.28.0-main.abc1234", emptySet())
        val unseen = unseenSections(sections(), seen)
        assertEquals(
            listOf(null, "4.31.0", "4.30.0", "4.29.0"),
            unseen.map { it.version },
        )
    }

    @Test
    fun `a release at or below the seen version is not shown again`() {
        val seen = WhatsNewSeen(310, "4.30.0-main.abc1234", emptySet())
        val unseen = unseenSections(sections(), seen)
        assertEquals(listOf(null, "4.31.0"), unseen.map { it.version })
    }

    @Test
    fun `two builds of the same release do not re-show the acknowledged backlog`() {
        // The common case: no release in between, only merges. Acknowledging on
        // build A must silence A's pending entries on build B — a version-only
        // comparison would re-present the entire Unreleased section forever.
        val all = sections()
        val seen = WhatsNewSeen(320, "4.31.0-main.aaaaaaa", unreleasedEntryIds(all))
        assertTrue(unseenSections(all, seen).isEmpty())
    }

    @Test
    fun `only the entries added since acknowledgement are shown`() {
        val before = parseChangelogSections(changelog, maxReleases = 10)
        val seen = WhatsNewSeen(320, "4.31.0-main.aaaaaaa", unreleasedEntryIds(before))

        val after = parseChangelogSections(
            changelog.replace(
                "- **Pending fix B.** Prose.",
                "- **Pending fix B.** Prose.\n- **Brand new fix C.** Prose.",
            ),
            maxReleases = 10,
        )
        val unseen = unseenSections(after, seen)
        assertEquals(1, unseen.size)
        assertEquals(listOf("Brand new fix C"), unseen.single().entries.map { it.text })
    }

    @Test
    fun `an entry acknowledged while unreleased stays silent once it ships`() {
        // The id is a hash of the entry text precisely so it survives collation
        // moving the bullet from `## Unreleased` into a version section.
        val pending = parseChangelogSections(changelog, maxReleases = 10)
        val seen = WhatsNewSeen(320, "4.31.0-main.aaaaaaa", unreleasedEntryIds(pending))

        val released = parseChangelogSections(
            """
            # Changelog

            ## Unreleased

            ## v4.32.0 — 2026-08-25 — Ships the backlog

            ### Fixed

            - **Pending fix A ([#100](https://github.com/sceneview/sceneview/issues/100)).** Prose.
            - **Pending fix B.** Prose.
            - **Something genuinely new.** Prose.
            """.trimIndent(),
            maxReleases = 10,
        )
        val unseen = unseenSections(released, seen)
        assertEquals(
            listOf("Something genuinely new"),
            unseen.single().entries.map { it.text },
        )
    }

    @Test
    fun `a scope-prefixed bullet keeps its prose, not just the module label`() {
        // Regression, found on device: `**android-demo**: real headline` used to
        // reduce to "android-demo". Dozens of bullets carry that shape, so the
        // sheet rendered the same word over and over — and because the id is a
        // hash of the text, they collided on one id and crashed the LazyColumn.
        val parsed = parseChangelogSections(
            """
            ## Unreleased

            ### Fixed

            - **android-demo**: the bug-report sheet now dismisses itself. Long prose after.
            - **sceneview**: `orbitRadius` gained a distance-first overload. More prose.
            """.trimIndent(),
            maxReleases = 5,
        )
        val texts = parsed.single().entries.map { it.text }
        assertEquals(
            listOf(
                "android-demo: the bug-report sheet now dismisses itself",
                "sceneview: `orbitRadius` gained a distance-first overload",
            ),
            texts,
        )
        assertFalse(
            "two scope-prefixed bullets must not collapse onto one id",
            parsed.single().entries[0].id == parsed.single().entries[1].id,
        )
    }

    @Test
    fun `the same entry is never listed twice across sections`() {
        // A bullet restated in a later release must appear once. Duplicate ids
        // in one list are also a hard crash (duplicate LazyColumn key).
        val sections = parseChangelogSections(
            """
            ## Unreleased

            ### Fixed

            - **A repeated headline.** Prose.

            ## v4.31.0 — 2026-08-17

            ### Fixed

            - **A repeated headline.** Prose.
            - **Something else.** Prose.
            """.trimIndent(),
            maxReleases = 5,
        )
        val unseen = unseenSections(sections, WhatsNewSeen(300, "4.28.0-main.a", emptySet()))
        val ids = unseen.flatMap { section -> section.entries.map { it.id } }
        assertEquals("no id may repeat across the rendered list", ids.size, ids.toSet().size)
        // Newest-first: the unreleased occurrence is the one kept.
        assertTrue(unseen.first().isUnreleased)
        assertEquals(listOf("Something else"), unseen[1].entries.map { it.text })
    }

    @Test
    fun `italic emphasis is stripped, arithmetic is not`() {
        // Found on device: bold is removed by a plain `**` replacement, which
        // leaves `*you*` intact and ships the asterisks to the screen.
        val parsed = parseChangelogSections(
            """
            ## Unreleased

            ### Added

            - **A thing.** What changed since the last build *you* signed off.
            - **Spacing 2 * 3 stays.** Prose.
            """.trimIndent(),
            maxReleases = 5,
        )
        assertEquals("A thing", parsed.single().entries[0].text)
        assertEquals("Spacing 2 * 3 stays", parsed.single().entries[1].text)
        assertEquals(
            "emphasis must not change an entry's identity",
            whatsNewEntryId("the last build you signed off"),
            whatsNewEntryId("the last build *you* signed off"),
        )
    }

    @Test
    fun `no marker shows nothing rather than the whole history`() {
        assertTrue(unseenSections(sections(), seen = null).isEmpty())
    }

    @Test
    fun `entry id ignores the reference the collator attaches`() {
        // The same sentence, before and after collation appends its issue link.
        assertEquals(
            whatsNewEntryId("Pending fix A"),
            whatsNewEntryId("Pending fix A ([#100](https://github.com/sceneview/sceneview/issues/100))"),
        )
    }

    @Test
    fun `entry id survives cosmetic churn but distinguishes real entries`() {
        assertEquals(whatsNewEntryId("A  fixed   thing"), whatsNewEntryId("a fixed thing"))
        assertEquals(whatsNewEntryId("`Node` resize"), whatsNewEntryId("Node resize"))
        assertFalse(whatsNewEntryId("A fixed thing") == whatsNewEntryId("Another fixed thing"))
    }

    @Test
    fun `base version strips the build suffix so only a release moves the axis`() {
        assertEquals("4.31.0", baseVersionOf("4.31.0-main.abc1234"))
        assertEquals("4.31.0", baseVersionOf("4.31.0+ci.7"))
        assertEquals("4.31.0", baseVersionOf("4.31.0"))
    }

    @Test
    fun `version comparison is numeric, not lexicographic`() {
        // The bug this guards: "4.9.0" > "4.31.0" as strings, which would hide
        // every release after a tester's marker for the rest of the 4.x line.
        assertTrue(compareVersions("4.31.0", "4.9.0") > 0)
        assertTrue(compareVersions("4.30.0", "4.31.0") < 0)
        assertEquals(0, compareVersions("4.31", "4.31.0"))
    }

    @Test
    fun `an empty unreleased placeholder is not a section`() {
        val parsed = parseChangelogSections(
            "# Changelog\n\n## Unreleased\n\n## v4.31.0 — 2026-08-17\n\n### Added\n\n- **Thing.** Prose.",
            maxReleases = 5,
        )
        assertTrue("the committed placeholder must not render", parsed.none { it.isUnreleased })
    }

    @Test
    fun `the shipped card API is unchanged by the section refactor`() {
        val releases = parseWhatsNew(changelog, maxReleases = 3)
        assertEquals(listOf("4.31.0", "4.30.0", "4.29.0"), releases.map { it.version })
        assertEquals("Latest", releases.first().title)
        // The card has always shown code spans stripped.
        assertEquals("Shipped in 4.31", releases.first().highlights.single().headline)
    }

    @Test
    fun `the sheet opens itself once, when there is something to show`() {
        assertTrue(
            shouldAutoOpenWhatsNew(
                qaMode = false,
                hasUnseen = true,
                alreadyShownThisProcess = false,
            )
        )
        assertFalse(
            "nothing pending, nothing to open",
            shouldAutoOpenWhatsNew(
                qaMode = false,
                hasUnseen = false,
                alreadyShownThisProcess = false,
            )
        )
        assertFalse(
            "once per process: returning from a demo must not re-open it",
            shouldAutoOpenWhatsNew(
                qaMode = false,
                hasUnseen = true,
                alreadyShownThisProcess = true,
            )
        )
    }

    @Test
    fun `a QA launch never lands on the sheet`() {
        // #3444: `--ez qa_mode true` deep-links into one demo. A modal that opens
        // itself over that demo eats the flow's gestures and ends up in the capture.
        assertFalse(
            shouldAutoOpenWhatsNew(
                qaMode = true,
                hasUnseen = true,
                alreadyShownThisProcess = false,
            )
        )
    }
}
