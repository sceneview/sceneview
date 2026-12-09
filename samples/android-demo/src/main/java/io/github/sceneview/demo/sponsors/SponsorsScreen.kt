package io.github.sceneview.demo.sponsors

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import io.github.sceneview.demo.R
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.ScrollAwareTopBar
import io.github.sceneview.demo.ui.explore.components.AsyncNetworkImage
import io.github.sceneview.demo.ui.openAboutLink

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SponsorsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val feed by produceState<SponsorsFeed?>(null, context) {
        SponsorsRepository(context.cacheDir).load().collect { value = it }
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
        val current = feed
        if (current == null) {
            Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(insets),
                contentPadding = PaddingValues(SceneViewTokens.Space.md),
                verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
            ) {
                if (current.sponsors.isEmpty()) {
                    item {
                        Text(stringResource(R.string.sponsors_empty), style = MaterialTheme.typography.titleMedium)
                    }
                }
                current.sponsors.groupBy { it.tier }.forEach { (tier, sponsors) ->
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
                    items(sponsors) { sponsor -> SponsorRow(sponsor, onOpenLink = context::openAboutLink) }
                }
                item {
                    Button(onClick = { context.openAboutLink(current.becomeSponsorUrl) }) {
                        Text(stringResource(R.string.sponsors_join))
                    }
                }
            }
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
