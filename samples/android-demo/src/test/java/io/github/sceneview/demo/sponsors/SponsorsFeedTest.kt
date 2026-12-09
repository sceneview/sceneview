package io.github.sceneview.demo.sponsors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class SponsorsFeedTest {
    @Test fun `reads version one and ignores unknown fields`() {
        val feed = parseSponsorsFeed(
            """{"version":1,"updated":"2026-12-09","extra":{"count":2},
                "becomeSponsorUrl":"https://example.org/join","sponsors":[
                {"name":"North","tier":"gold","logo":"https://example.org/n.png",
                 "url":"https://example.org/north","extra":true}]}""",
        )
        assertEquals(
            SponsorsFeed(
                listOf(Sponsor("North", SponsorTier.Gold, "https://example.org/n.png", "https://example.org/north")),
                "https://example.org/join",
            ),
            feed,
        )
    }

    @Test fun `an empty array is a valid response with the default contribution link`() {
        val feed = requireNotNull(parseSponsorsFeed("""{"version":1,"sponsors":[]}"""))
        assertEquals(emptyList<Sponsor>(), feed.sponsors)
        assertEquals("https://opencollective.com/sceneview/contribute", feed.becomeSponsorUrl)
    }

    @Test fun `requires a name and a known tier but links and logos are optional`() {
        val feed = requireNotNull(parseSponsorsFeed(
            """{"version":1,"sponsors":[null,{},{"tier":"silver"},{"name":" " ,"tier":"gold"},
                {"name":"No tier"},{"name":"Other","tier":"bronze"},{"name":123,"tier":"gold"},
                {"name":"  South  ","tier":"silver"}]}""",
        ))
        assertEquals(listOf(Sponsor("South", SponsorTier.Silver, null, null)), feed.sponsors)
    }

    @Test fun `only absolute HTTPS links and logos survive`() {
        val feed = requireNotNull(parseSponsorsFeed(
            """{"version":1,"becomeSponsorUrl":"http://example.org/join","sponsors":[
                {"name":"A","tier":"gold","url":"http://example.org","logo":"http://example.org/a.png"},
                {"name":"B","tier":"gold","url":"javascript:alert(1)","logo":"/relative.png"},
                {"name":"C","tier":"silver","url":"https:///no-host","logo":"https://not a host"}]}""",
        ))
        assertEquals(listOf("A", "B", "C"), feed.sponsors.map { it.name })
        feed.sponsors.forEach {
            assertNull(it.url)
            assertNull(it.logo)
        }
        assertEquals("https://opencollective.com/sceneview/contribute", feed.becomeSponsorUrl)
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
