package io.github.sceneview.demo.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.sceneview.demo.R
import io.github.sceneview.demo.ui.AboutActionRow

/** A voluntary support entry after the last demo, sharing About's outlined row. */
@Composable
internal fun HomeSupportEntry(onClick: () -> Unit, modifier: Modifier = Modifier) {
    AboutActionRow(
        title = stringResource(R.string.support_entry_title),
        subtitle = stringResource(R.string.support_entry_body),
        external = false,
        outlined = true,
        onClick = onClick,
        modifier = modifier,
    )
}
