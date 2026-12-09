package io.github.sceneview.demo.sponsors

import android.util.JsonReader
import android.util.JsonToken
import java.io.IOException
import java.io.StringReader
import java.net.URI
import java.net.URISyntaxException

internal enum class SponsorTier { Gold, Silver }

internal data class Sponsor(
    val name: String,
    val tier: SponsorTier,
    val logo: String?,
    val url: String?,
)

internal sealed interface SponsorsFeed {
    data object Loading : SponsorsFeed
    data object Unavailable : SponsorsFeed
    data class Loaded(val sponsors: List<Sponsor>) : SponsorsFeed
}

// The parser keeps only named Gold and Silver sponsors.
internal fun shouldShowSponsorsEntry(feed: SponsorsFeed): Boolean =
    feed is SponsorsFeed.Loaded && feed.sponsors.isNotEmpty()

/** A null result keeps the previous feed. A valid empty list replaces it. */
internal fun parseSponsorsFeed(body: String): SponsorsFeed.Loaded? = try {
    JsonReader(StringReader(body)).use { reader ->
        var version: String? = null
        var sponsors: List<Sponsor>? = null
        reader.readFields { field ->
            when (field) {
                "version" -> version = reader.readString(JsonToken.NUMBER)
                "sponsors" -> sponsors = reader.readSponsors()
                else -> reader.skipValue()
            }
        }
        if (reader.peek() != JsonToken.END_DOCUMENT || version != "1") return@use null
        sponsors?.let { SponsorsFeed.Loaded(it) }
    }
} catch (_: IOException) {
    null
} catch (_: IllegalStateException) {
    null
} catch (_: NumberFormatException) {
    // JsonReader decodes Unicode escapes as hexadecimal integers.
    null
}

private fun JsonReader.readSponsors(): List<Sponsor>? {
    if (peek() != JsonToken.BEGIN_ARRAY) {
        skipValue()
        return null
    }
    beginArray()
    val explicitlyEmpty = !hasNext()
    val sponsors = buildList {
        while (hasNext()) readSponsor()?.let { add(it) }
    }
    endArray()
    return if (explicitlyEmpty || sponsors.isNotEmpty()) sponsors.sortedBy(Sponsor::tier) else null
}

private fun JsonReader.readSponsor(): Sponsor? {
    var name: String? = null
    var tier: SponsorTier? = null
    var logo: String? = null
    var url: String? = null
    readFields { field ->
        when (field) {
            "name" -> name = readString()?.trim()?.takeIf { it.isNotEmpty() }
            "tier" -> tier = when (readString()) {
                "gold" -> SponsorTier.Gold
                "silver" -> SponsorTier.Silver
                else -> null
            }
            "logo" -> logo = httpsUri(readString())?.toString()
            "url" -> url = httpsUri(readString())?.takeUnless { it.isFundingPage() }?.toString()
            else -> skipValue()
        }
    }
    return Sponsor(name ?: return null, tier ?: return null, logo, url)
}

private inline fun JsonReader.readFields(readField: (String) -> Unit) {
    if (peek() != JsonToken.BEGIN_OBJECT) {
        skipValue()
        return
    }
    beginObject()
    while (hasNext()) readField(nextName())
    endObject()
}

private fun JsonReader.readString(token: JsonToken = JsonToken.STRING): String? {
    if (peek() == token) return nextString()
    skipValue()
    return null
}

private fun httpsUri(raw: String?): URI? = try {
    raw?.let(::URI)?.takeIf { it.scheme.equals("https", ignoreCase = true) && it.host != null }
} catch (_: URISyntaxException) {
    null
}

// The curated url field is for a sponsor's website. Drop known fundraising destinations
// if they are accidentally published there. Its name and logo can still be displayed.
private fun URI.isFundingPage(): Boolean {
    val domain = host.lowercase().trimEnd('.')
    val segments = normalize().path.lowercase().split('/').filter { it.isNotEmpty() }
    val page = segments.joinToString("/").removeSuffix("/index.html")
    return fundingDomains.any { domain == it || domain.endsWith(".$it") } ||
        segments.any { it.substringBefore('.') in donationPaths } ||
        (domain.removePrefix("www.") == "github.com" &&
            (segments.firstOrNull() == "sponsors" || rawQuery.orEmpty().split('&').any { it.lowercase() == "sponsor=1" })) ||
        (domain in sceneViewDomains && page in sceneViewFundingPaths)
}

private val fundingDomains = setOf("opencollective.com", "ko-fi.com", "buymeacoffee.com", "paypal.me")
private val donationPaths = setOf("donate", "donation", "donations")
private val sceneViewDomains = setOf("sceneview.dev", "www.sceneview.dev", "sceneview.github.io")
private val sceneViewFundingPaths = setOf("sponsors", "sponsors.html", "go/polar", "go/sponsor")
