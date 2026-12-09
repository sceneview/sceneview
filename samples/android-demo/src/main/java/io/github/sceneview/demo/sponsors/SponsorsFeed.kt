package io.github.sceneview.demo.sponsors

import android.util.JsonReader
import android.util.JsonToken
import java.io.IOException
import java.io.StringReader
import java.net.URI
import java.net.URISyntaxException

private const val DEFAULT_SPONSOR_URL = "https://opencollective.com/sceneview/contribute"

internal enum class SponsorTier { Gold, Silver }

internal data class Sponsor(
    val name: String,
    val tier: SponsorTier,
    val logo: String?,
    val url: String?,
)

internal data class SponsorsFeed(
    val sponsors: List<Sponsor> = emptyList(),
    val becomeSponsorUrl: String = DEFAULT_SPONSOR_URL,
)

/** A null result keeps the previous feed. A valid empty list replaces it. */
internal fun parseSponsorsFeed(body: String): SponsorsFeed? = try {
    JsonReader(StringReader(body)).use { reader ->
        var version: String? = null
        var sponsors: List<Sponsor>? = null
        var becomeSponsorUrl = DEFAULT_SPONSOR_URL
        reader.readFields { field ->
            when (field) {
                "version" -> version = reader.readString(JsonToken.NUMBER)
                "becomeSponsorUrl" -> becomeSponsorUrl = httpsUrl(reader.readString()) ?: DEFAULT_SPONSOR_URL
                "sponsors" -> sponsors = reader.readSponsors()
                else -> reader.skipValue()
            }
        }
        if (reader.peek() != JsonToken.END_DOCUMENT || version != "1") return@use null
        sponsors?.let { SponsorsFeed(it, becomeSponsorUrl) }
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
    val sponsors = buildList {
        while (hasNext()) readSponsor()?.let { add(it) }
    }
    endArray()
    return sponsors.sortedBy(Sponsor::tier)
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
            "logo" -> logo = httpsUrl(readString())
            "url" -> url = httpsUrl(readString())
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

private fun httpsUrl(raw: String?): String? = raw?.takeIf { value ->
    try {
        val uri = URI(value)
        uri.scheme.equals("https", ignoreCase = true) && uri.host != null
    } catch (_: URISyntaxException) {
        false
    }
}
