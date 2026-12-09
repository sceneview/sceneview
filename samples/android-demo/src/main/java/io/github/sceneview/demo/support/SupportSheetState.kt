package io.github.sceneview.demo.support

import androidx.compose.runtime.staticCompositionLocalOf
import io.github.sceneview.demo.R

/** Inputs to the Play sheet, from either the billing client or a debug launch preview. */
internal data class PlayDonationState(
    val availability: SupportBilling.Availability,
    val prices: Map<String, String?> = emptyMap(),
    val outcome: SupportBilling.Outcome? = null,
    val inFlight: String? = null,
)

internal val PreviewPrices = mapOf(
    SupportTier.Tiny.productId to "$0.99",
    SupportTier.Small.productId to "$2.99",
    SupportTier.Medium.productId to "$9.99",
    SupportTier.Large.productId to "$24.99",
)

internal val LocalSupportPreview = staticCompositionLocalOf<PlayDonationState?> { null }

internal fun supportPreview(value: String?): PlayDonationState? = when (value) {
    "ready" -> PlayDonationState(SupportBilling.Availability.Ready, PreviewPrices)
    "unavailable" -> PlayDonationState(SupportBilling.Availability.Unavailable)
    "thanks" -> PlayDonationState(SupportBilling.Availability.Ready, outcome = SupportBilling.Outcome.Thanks)
    "pending" -> PlayDonationState(SupportBilling.Availability.Ready, outcome = SupportBilling.Outcome.Pending)
    else -> null
}

internal fun DonationMode.liveBilling(preview: PlayDonationState?): SupportBilling? =
    if (this == DonationMode.Play && preview == null) SupportBilling else null

/** The actions the sheet can actually offer, using only products returned by Play. */
internal data class SupportOffer(val tier: SupportTier, val price: String)

internal enum class SupportSheetAction { Loading, Donate, PlayUnavailable, Thanks, Pending }

internal data class SupportSheetState(
    val action: SupportSheetAction,
    val offers: List<SupportOffer> = emptyList(),
    val selected: SupportOffer? = null,
)

internal fun supportSheetState(
    availability: SupportBilling.Availability,
    prices: Map<String, String?>,
    outcome: SupportBilling.Outcome?,
    selectedTier: SupportTier? = null,
): SupportSheetState {
    val action = when (outcome) {
        SupportBilling.Outcome.Thanks -> SupportSheetAction.Thanks
        SupportBilling.Outcome.Pending -> SupportSheetAction.Pending
        else -> when (availability) {
            SupportBilling.Availability.Connecting -> SupportSheetAction.Loading
            SupportBilling.Availability.Unavailable -> SupportSheetAction.PlayUnavailable
            SupportBilling.Availability.Ready -> SupportSheetAction.Donate
        }
    }
    if (action != SupportSheetAction.Donate) return SupportSheetState(action)
    val offers = SupportTier.entries.mapNotNull { tier ->
        prices[tier.productId]?.takeIf { it.isNotBlank() }?.let { SupportOffer(tier, it) }
    }
    if (offers.isEmpty()) return SupportSheetState(SupportSheetAction.PlayUnavailable)
    return SupportSheetState(
        action = action,
        offers = offers,
        selected = offers.firstOrNull { it.tier == selectedTier } ?: offers.first(),
    )
}

internal enum class SupportMoment { Sample, ArPlacement }

internal fun supportHeadline(mode: SupportSheetMode, moment: SupportMoment): Int = when {
    mode != SupportSheetMode.Prompt -> R.string.support_sheet_title
    moment == SupportMoment.ArPlacement -> R.string.support_sheet_title_ar
    else -> R.string.support_sheet_title_sample
}
