package io.github.sceneview.demo.demos.internal

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A service cooldown, persisted by the screen so a navigation or rotation cannot repeat it. */
internal data class AskQuota(val untilMillis: Long = 0, val announcedUntilMillis: Long = 0) {
    fun remainingSeconds(nowMillis: Long): Long = ((untilMillis - nowMillis + 999) / 1000).coerceAtLeast(0)
    fun blocked(nowMillis: Long): Boolean = untilMillis > nowMillis
    fun shouldAnnounce(nowMillis: Long): Boolean = blocked(nowMillis) && announcedUntilMillis != untilMillis
    fun announced(): AskQuota = copy(announcedUntilMillis = untilMillis)

    fun reached(nowMillis: Long, retryAfterSeconds: Long?): AskQuota {
        // A duplicated failure must not extend or re-announce a cooldown already being shown.
        if (blocked(nowMillis)) return this
        val seconds = (retryAfterSeconds ?: 60L).coerceIn(1, 7 * 24 * 60 * 60L)
        return copy(untilMillis = nowMillis + seconds * 1000)
    }
}

internal fun isAskQuotaFailure(reason: String): Boolean {
    val text = reason.lowercase(Locale.ROOT)
    return "429" in text || "quota" in text || "rate_limit" in text || "rate limit" in text
}

/** HTTP Retry-After supports delta seconds and an HTTP date. No invented midnight reset. */
internal fun askRetryAfterSeconds(header: String?, nowMillis: Long): Long? =
    header?.trim()?.let { value ->
        value.toLongOrNull()?.coerceAtLeast(1) ?: runCatching {
            ((ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - nowMillis + 999) / 1000)
                .coerceAtLeast(1)
        }.getOrNull()
    }

internal fun askCountdown(seconds: Long): String =
    "%02d:%02d:%02d".format(Locale.ROOT, seconds / 3600, seconds / 60 % 60, seconds % 60)
