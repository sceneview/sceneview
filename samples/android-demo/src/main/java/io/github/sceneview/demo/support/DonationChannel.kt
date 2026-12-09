package io.github.sceneview.demo.support

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.sceneview.demo.R
import io.github.sceneview.demo.telemetry.SupportResult

const val SUPPORT_OPEN_COLLECTIVE_URL = "https://opencollective.com/sceneview"
const val SUPPORT_GITHUB_SPONSORS_URL = "https://github.com/sponsors/sceneview"

/** Donation pages offered when Play billing is unavailable. */
internal enum class DonationChannel(@StringRes val label: Int, val url: String, val result: SupportResult) {
    OpenCollective(R.string.about_support_open_collective, SUPPORT_OPEN_COLLECTIVE_URL, SupportResult.OpenCollective),
    GitHubSponsors(R.string.about_support_github_sponsors, SUPPORT_GITHUB_SPONSORS_URL, SupportResult.GitHubSponsors),
}

@Composable
internal fun ExternalDonationLinks(onClick: (DonationChannel) -> Unit) {
    Column {
        for (channel in DonationChannel.entries) {
            TextButton(onClick = { onClick(channel) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(channel.label))
            }
        }
    }
}
