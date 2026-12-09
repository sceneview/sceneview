package io.github.sceneview.demo.sponsors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class SponsorsFeedTest {
    @Test fun `reads sponsor websites and ignores source and contribution metadata`() {
        val feed = parseSponsorsFeed(
            """{"version":1,"updated":"2026-12-09","source":"https://opencollective.com/sceneview","extra":{"count":2},
                "becomeSponsorUrl":"https://example.org/join","sponsors":[
                {"name":"North","tier":"gold","logo":"https://example.org/n.png",
                 "url":"https://example.org/north","extra":true},{"name":"South","tier":"silver"}]}""",
        )
        assertEquals(
            SponsorsFeed.Loaded(
                listOf(
                    Sponsor("North", SponsorTier.Gold, "https://example.org/n.png", "https://example.org/north"),
                    Sponsor("South", SponsorTier.Silver, null, null),
                ),
            ),
            feed,
        )
    }

    @Test fun `an empty sponsor list hides the About entry`() {
        val feed = requireNotNull(parseSponsorsFeed("""{"version":1,"sponsors":[]}"""))
        assertFalse(shouldShowSponsorsEntry(feed))
    }

    @Test fun `one Gold sponsor shows the About entry`() {
        val feed = requireNotNull(parseSponsorsFeed("""{"version":1,"sponsors":[{"name":"North","tier":"gold"}]}"""))
        assertTrue(shouldShowSponsorsEntry(feed))
    }

    @Test fun `requires a name and a known tier but links and logos are optional`() {
        val feed = requireNotNull(parseSponsorsFeed(
            """{"version":1,"sponsors":[null,{},{"tier":"silver"},{"name":" " ,"tier":"gold"},
                {"name":"No tier"},{"name":"Other","tier":"bronze"},{"name":123,"tier":"gold"},
                {"name":"  South  ","tier":"silver"}]}""",
        ))
        assertEquals(listOf(Sponsor("South", SponsorTier.Silver, null, null)), feed.sponsors)
        assertTrue(shouldShowSponsorsEntry(feed))
    }

    @Test fun `only absolute HTTPS links and logos survive`() {
        val feed = requireNotNull(parseSponsorsFeed(
            """{"version":1,"sponsors":[
                {"name":"A","tier":"gold","url":"http://example.org","logo":"http://example.org/a.png"},
                {"name":"B","tier":"gold","url":"javascript:alert(1)","logo":"/relative.png"},
                {"name":"C","tier":"silver","url":"https:///no-host","logo":"https://not a host"}]}""",
        ))
        assertEquals(listOf("A", "B", "C"), feed.sponsors.map { it.name })
        feed.sponsors.forEach {
            assertNull(it.url)
            assertNull(it.logo)
        }
    }

    @Test fun `fundraising pages in the website field leave the sponsor credit unlinked`() {
        listOf(
            "https://opencollective.com/sceneview",
            "https://WWW.OpenCollective.com./sceneview/contribute",
            "https://github.com/sponsors",
            "https://github.com/sponsors/sceneview",
            "https://sceneview.dev/go/polar/",
            "https://sceneview.dev/go/polar/index.html?from=demo",
            "https://sceneview.dev/go/sponsor/",
            "https://sceneview.dev/go/sponsor/index.html",
            "https://sceneview.dev/sponsors.html",
            "https://sceneview.dev/sponsors",
            "https://example.org/en/donate?amount=10",
            "https://github.com/chalk/chalk?sponsor=1",
            "https://github.com/chalk/chalk?tab=readme&SPONSOR=1",
        ).forEach { url ->
            val feed = requireNotNull(parseSponsorsFeed(
                """{"version":1,"sponsors":[{"name":"North","tier":"gold","url":"$url"}]}""",
            ))
            assertEquals(url, Sponsor("North", SponsorTier.Gold, null, null), feed.sponsors.single())
        }
    }

    @Test fun `a GitHub repository without the sponsor parameter stays linked`() {
        val url = "https://github.com/chalk/chalk?tab=readme"
        val feed = requireNotNull(parseSponsorsFeed(
            """{"version":1,"sponsors":[{"name":"North","tier":"gold","url":"$url"}]}""",
        ))
        assertEquals(url, feed.sponsors.single().url)
    }

    @Test fun `HTTPS logos are accepted regardless of their path`() {
        listOf(
            "mark.png", "mark.WEBP?version=1", "mark.jpg#logo", "mark.svg",
            "mark.gif", "mark.jpeg", "logo?format=jpg", "",
        ).forEach { path ->
            val url = "https://example.org/$path"
            val feed = requireNotNull(parseSponsorsFeed(
                """{"version":1,"sponsors":[{"name":"North","tier":"gold","logo":"$url"}]}""",
            ))
            assertEquals(path, url, feed.sponsors.single().logo)
        }
    }

    @Test fun `Gold precedes Silver and ties keep their published order`() {
        val feed = requireNotNull(parseSponsorsFeed(
            """{"version":1,"sponsors":[{"name":"S2","tier":"silver"},{"name":"G2","tier":"gold"},
                {"name":"S1","tier":"silver"},{"name":"G1","tier":"gold"}]}""",
        ))
        assertEquals(listOf("G2", "G1", "S2", "S1"), feed.sponsors.map { it.name })
    }

    @Test fun `rejects malformed or incomplete documents and unsupported versions`() {
        listOf(
            "", "{", "[]", "{}", """{"sponsors":[]}""", """{"version":1}""",
            """{"version":1,"sponsors":null}""", """{"version":1,"sponsors":{}}""",
            """{"version":"1","sponsors":[]}""", """{"version":2,"sponsors":[]}""",
            """{"version":1,"sponsors":[unquoted]}""",
            """{"version":1,"sponsors":[{"tier":"gold","name":"\uXXXX"}]}""",
            """{"version":1,"sponsors":[]} trailing""",
        ).forEach { assertNull(it, parseSponsorsFeed(it)) }
    }
}
