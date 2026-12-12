@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.telemetry

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoModalBottomSheet
import io.github.sceneview.demo.theme.SceneViewTokens

/**
 * Hosts the notification pre-prompt over the tab host. A return counts when navigation
 * reveals the same tab-host entry that was directly underneath a catalogue demo.
 */
@Composable
fun PushPromptHost(
    navController: NavController,
    onHome: Boolean,
    isCatalogueRedirectPending: () -> Boolean,
) {
    val context = LocalContext.current
    val policy = remember { PushPromptPolicy(Telemetry.promptStore(context)) }
    val catalogueRedirectPending by rememberUpdatedState(isCatalogueRedirectPending)
    var showing by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        policy.onAnswered()
        Telemetry.analytics.log(
            AnalyticsEvent.PushPromptResult(if (granted) PromptResult.Granted else PromptResult.Denied),
        )
        if (granted) Telemetry.acceptPush(context) else Telemetry.refreshUserProperties(context)
    }

    DisposableEffect(navController, policy) {
        var returnTarget: NavBackStackEntry? = null
        val listener = NavController.OnDestinationChangedListener { controller, destination, _ ->
            val entry = controller.currentBackStackEntry ?: return@OnDestinationChangedListener
            val returned = entry === returnTarget
            // Consume the target before evaluating the prompt. An initial callback, a
            // repeated callback on the list, or an activity resume cannot replay a return.
            returnTarget = null
            if (destination.route?.startsWith("demo/") == true) {
                val demoId = entry.arguments?.getString("id")
                if (demoId != null && ALL_DEMOS.any { it.id == demoId }) {
                    policy.onDemoOpened(demoId)
                    returnTarget = controller.previousBackStackEntry
                        ?.takeIf { it.destination.route == "list" }
                }
            }
            if (returned && !catalogueRedirectPending()) {
                // Below Android 13 the sheet is the opt-in if the system allows posting.
                val eligible = !showing && Telemetry.firebaseAvailable &&
                    !Telemetry.notificationsEnabled &&
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ||
                        Telemetry.systemAllowsNotifications(context))
                if (policy.onReturnedHome(eligible, SessionAsks.pushPromptAllowed())) {
                    policy.onShown()
                    SessionAsks.onPushPromptShown()
                    Telemetry.analytics.log(AnalyticsEvent.PushPromptShown)
                    showing = true
                }
            }
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }

    if (showing && onHome) {
        PushPromptSheet(
            onNotifyMe = {
                showing = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    policy.onAnswered()
                    Telemetry.analytics.log(AnalyticsEvent.PushPromptResult(PromptResult.Granted))
                    Telemetry.acceptPush(context)
                }
            },
            onNotNow = {
                showing = false
                policy.onLater()
                Telemetry.analytics.log(AnalyticsEvent.PushPromptResult(PromptResult.NotNow))
            },
        )
    }
}

/** "Get notified when new samples land" — Notify me / Not now. */
@Composable
fun PushPromptSheet(onNotifyMe: () -> Unit, onNotNow: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    DemoModalBottomSheet(onDismissRequest = onNotNow, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = SceneViewTokens.Space.lg)
                .padding(bottom = SceneViewTokens.Space.lg),
            verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
        ) {
            Icon(
                imageVector = Icons.Outlined.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(SceneViewTokens.Space.xl),
            )
            Text(
                text = stringResource(R.string.push_prompt_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.push_prompt_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onNotifyMe,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = SceneViewTokens.Space.md),
            ) {
                Text(stringResource(R.string.push_prompt_notify_me))
            }
            TextButton(onClick = onNotNow, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.push_prompt_not_now), textAlign = TextAlign.Center)
            }
        }
    }
}
