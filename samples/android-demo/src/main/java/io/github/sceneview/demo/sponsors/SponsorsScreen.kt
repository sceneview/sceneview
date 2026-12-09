package io.github.sceneview.demo.sponsors

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sceneview.demo.R
import io.github.sceneview.demo.telemetry.AnalyticsEvent
import io.github.sceneview.demo.telemetry.DemoAnalytics
import io.github.sceneview.demo.telemetry.SCREEN_CLASS_TAB
import io.github.sceneview.demo.telemetry.Telemetry
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.ScrollAwareTopBar
import io.github.sceneview.demo.ui.explore.components.AsyncNetworkImage
import io.github.sceneview.demo.ui.openAboutLink
import kotlinx.coroutines.flow.StateFlow

/** Donations in the Play build use in-app billing. Only sponsor websites may be opened here. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SponsorsScreen(
    feed: StateFlow<SponsorsFeed>,
    onBack: () -> Unit,
    analytics: DemoAnalytics = Telemetry.analytics,
) {
    var loggedScreenView by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!loggedScreenView) {
            analytics.log(AnalyticsEvent.ScreenView(screenName = "sponsors", screenClass = SCREEN_CLASS_TAB))
            loggedScreenView = true
        }
    }

    val state = feed.collectAsStateWithLifecycle().value
    if (state is SponsorsFeed.Loaded && state.sponsors.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            ScrollAwareTopBar(
                title = stringResource(R.string.sponsors_title),
                scrollBehavior = scroll,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.samples_back))
                    }
                },
            )
        },
    ) { insets ->
        val content = Modifier.padding(insets)
        when (state) {
            SponsorsFeed.Loading -> LinearProgressIndicator(modifier = content.fillMaxWidth())
            SponsorsFeed.Unavailable -> Text(
                text = stringResource(R.string.sponsors_unavailable),
                modifier = content.padding(SceneViewTokens.Space.md),
            )
            is SponsorsFeed.Loaded -> SponsorList(state.sponsors, modifier = content)
        }
    }
}

@Composable
private fun SponsorList(sponsors: List<Sponsor>, modifier: Modifier) {
    val context = LocalContext.current
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(SceneViewTokens.Space.md),
        verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
    ) {
        sponsors.groupBy { it.tier }.forEach { (tier, members) ->
            item {
                val title = when (tier) {
                    SponsorTier.Gold -> R.string.sponsors_gold
                    SponsorTier.Silver -> R.string.sponsors_silver
                }
                Text(
                    text = stringResource(title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            items(members) { sponsor -> SponsorRow(sponsor, onOpenLink = context::openAboutLink) }
        }
    }
}

@Composable
private fun SponsorRow(sponsor: Sponsor, onOpenLink: (String) -> Unit) {
    val url = sponsor.url
    val link = if (url == null) Modifier else Modifier.clickable(role = Role.Button) { onOpenLink(url) }
    Row(
        modifier = Modifier.fillMaxWidth().then(link).heightIn(min = SceneViewTokens.Layout.touchTarget),
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        sponsor.logo?.let { logo ->
            AsyncNetworkImage(
                url = logo,
                contentDescription = null,
                modifier = Modifier.size(SceneViewTokens.About.appIcon),
                contentScale = ContentScale.Fit,
            )
        }
        Text(sponsor.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (url != null) Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
    }
}
