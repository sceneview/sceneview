package io.github.sceneview.demo.telemetry

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * The consent behind About -> Privacy & notifications -> "Share usage statistics", the
 * Notifications switch and the pre-prompt's memory.
 *
 * Usage statistics and crash reports follow the consent ([TelemetryConsent]): off until explicitly
 * enabled in the EEA, the UK and Switzerland, on by default elsewhere. The switch gives or withdraws it.
 * Notifications default to **off**: push is opt-in, turned on by the pre-prompt (the system
 * permission on Android 13+, "Notify me" below) or by the switch. No FCM token exists before that.
 */
class TelemetryPrefs(context: Context) : PushPromptStore, PushDisableStore, PushCadenceStore, ConsentStore {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override var consentState: ConsentState
        get() = ConsentState.fromKey(prefs.getString(KEY_CONSENT_STATE, null))
        set(value) = prefs.edit { putString(KEY_CONSENT_STATE, value.key) }

    override var consentAt: Long
        get() = prefs.getLong(KEY_CONSENT_AT, 0L)
        set(value) = prefs.edit { putLong(KEY_CONSENT_AT, value) }

    override var consentVersion: Int
        get() = prefs.getInt(KEY_CONSENT_VERSION, 0)
        set(value) = prefs.edit { putInt(KEY_CONSENT_VERSION, value) }

    override var legacyAnalyticsEnabled: Boolean?
        get() = if (prefs.contains(KEY_LEGACY_ANALYTICS)) prefs.getBoolean(KEY_LEGACY_ANALYTICS, true) else null
        set(value) = prefs.edit {
            if (value == null) remove(KEY_LEGACY_ANALYTICS) else putBoolean(KEY_LEGACY_ANALYTICS, value)
        }

    var notificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS, false)
        set(value) = prefs.edit { putBoolean(KEY_NOTIFICATIONS, value) }

    /** A push opt-out whose unsubscribe or token deletion has not succeeded yet (offline). */
    override var pushDisablePending: Boolean
        get() = prefs.getBoolean(KEY_PUSH_DISABLE_PENDING, false)
        set(value) = prefs.edit { putBoolean(KEY_PUSH_DISABLE_PENDING, value) }

    override var homeReturns: Int
        get() = prefs.getInt(KEY_HOME_RETURNS, 0)
        set(value) = prefs.edit { putInt(KEY_HOME_RETURNS, value) }

    override var openedDemoIds: Set<String>
        get() = prefs.getStringSet(KEY_OPENED_DEMO_IDS, null).orEmpty()
        set(value) = prefs.edit { putStringSet(KEY_OPENED_DEMO_IDS, value) }

    override var timesShown: Int
        get() = prefs.getInt(KEY_TIMES_SHOWN, 0)
        set(value) = prefs.edit { putInt(KEY_TIMES_SHOWN, value) }

    override var snoozedUntil: Long
        get() = prefs.getLong(KEY_SNOOZED_UNTIL, 0L)
        set(value) = prefs.edit { putLong(KEY_SNOOZED_UNTIL, value) }

    override var settled: Boolean
        get() = prefs.getBoolean(KEY_SETTLED, false)
        set(value) = prefs.edit { putBoolean(KEY_SETTLED, value) }

    override var pushPostedAt: List<Long>
        get() = prefs.getString(KEY_PUSH_POSTED_AT, null).orEmpty()
            .split(',').mapNotNull { it.trim().toLongOrNull() }
        set(value) = prefs.edit { putString(KEY_PUSH_POSTED_AT, value.joinToString(",")) }

    private companion object {
        const val FILE = "sceneview_demo_telemetry"
        const val KEY_CONSENT_STATE = "consent_state"
        const val KEY_CONSENT_AT = "consent_at"
        const val KEY_CONSENT_VERSION = "consent_version"

        /** The pre-consent About switch: read once by [TelemetryConsent.migrate], then removed. */
        const val KEY_LEGACY_ANALYTICS = "analytics_enabled"
        const val KEY_NOTIFICATIONS = "notifications_enabled"
        const val KEY_PUSH_DISABLE_PENDING = "push_disable_pending"
        // The old counter included route redirects and carried no evidence of distinct demos.
        const val KEY_HOME_RETURNS = "push_prompt_demo_returns"
        const val KEY_OPENED_DEMO_IDS = "push_prompt_opened_demo_ids"
        const val KEY_TIMES_SHOWN = "push_prompt_times_shown"
        const val KEY_SNOOZED_UNTIL = "push_prompt_snoozed_until"
        const val KEY_SETTLED = "push_prompt_settled"
        const val KEY_PUSH_POSTED_AT = "push_posted_at"
    }
}
