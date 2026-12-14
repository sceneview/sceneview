package io.github.sceneview.demo.support

import androidx.annotation.StringRes
import io.github.sceneview.demo.R
import io.github.sceneview.demo.telemetry.SupportResult

const val SUPPORT_OPEN_COLLECTIVE_URL = "https://opencollective.com/sceneview"
const val SUPPORT_GITHUB_SPONSORS_URL = "https://github.com/sponsors/sceneview"

internal enum class DonationMode { Play, External }

internal fun donationMode(installer: String?): DonationMode =
    if (installer == "com.android.vending") DonationMode.Play else DonationMode.External

/** Donation pages offered for installs outside Google Play. */
internal enum class DonationChannel(@StringRes val label: Int, val url: String, val result: SupportResult) {
    OpenCollective(R.string.about_support_open_collective, SUPPORT_OPEN_COLLECTIVE_URL, SupportResult.OpenCollective),
    GitHubSponsors(R.string.about_support_github_sponsors, SUPPORT_GITHUB_SPONSORS_URL, SupportResult.GitHubSponsors),
}
