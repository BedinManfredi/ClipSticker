package com.bedinmanfredi.opensticker.onboarding

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon as PlatformIcon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.recording.RecordTileService
import com.bedinmanfredi.opensticker.ui.components.AppCard
import com.bedinmanfredi.opensticker.ui.components.PrimaryButton
import com.bedinmanfredi.opensticker.ui.components.TextAction
import com.bedinmanfredi.opensticker.ui.theme.AppShapes
import com.bedinmanfredi.opensticker.ui.theme.AppTheme
import com.bedinmanfredi.opensticker.ui.theme.AppType
import com.bedinmanfredi.opensticker.ui.theme.Spacing

private const val SETUP_STEPS = 3

@Composable
fun OnboardingScreen(onFinished: (startRecording: Boolean) -> Unit, viewModel: OnboardingViewModel = viewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    val notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.next() }

    when (state.step) {
        OnboardingStep.OVERLAY -> StepLayout(
            stepNumber = 1,
            icon = R.drawable.ic_onboarding_overlay,
            title = stringResource(R.string.onboarding_overlay_title),
            text = stringResource(R.string.onboarding_overlay_text),
            primaryLabel = stringResource(R.string.onboarding_overlay_action),
            onPrimary = {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                )
            }
        ) {
            AppCard {
                Text(
                    stringResource(R.string.onboarding_overlay_help_title),
                    style = AppType.bodySmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = AppTheme.colors.onBackground
                )
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    listOf(
                        R.string.onboarding_overlay_help_1,
                        R.string.onboarding_overlay_help_2,
                        R.string.onboarding_overlay_help_3,
                        R.string.onboarding_overlay_help_4
                    ).forEach { line ->
                        Text(
                            stringResource(line),
                            style = AppType.bodySmall,
                            color = AppTheme.colors.onSurfaceVariant
                        )
                    }
                }
                // Shortcut to the app's own page in the system settings, where the block is lifted.
                TextAction(
                    text = stringResource(R.string.onboarding_overlay_help_open),
                    onClick = {
                        try {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        } catch (_: Exception) {
                            context.startActivity(Intent(Settings.ACTION_SETTINGS))
                        }
                    }
                )
            }
        }

        OnboardingStep.NOTIFICATIONS -> StepLayout(
            stepNumber = 2,
            icon = R.drawable.ic_onboarding_notifications,
            title = stringResource(R.string.onboarding_notifications_title),
            text = stringResource(R.string.onboarding_notifications_text),
            primaryLabel = stringResource(R.string.onboarding_notifications_action),
            onPrimary = {
                if (Build.VERSION.SDK_INT >= 33) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    viewModel.next()
                }
            },
            secondaryLabel = stringResource(R.string.onboarding_later),
            onSecondary = viewModel::next
        )

        OnboardingStep.TILE -> {
            val canRequestTile = Build.VERSION.SDK_INT >= 33
            StepLayout(
                stepNumber = 3,
                icon = R.drawable.ic_onboarding_tile,
                title = stringResource(R.string.onboarding_tile_title),
                text = stringResource(R.string.onboarding_tile_text),
                primaryLabel = stringResource(
                    if (canRequestTile) R.string.onboarding_tile_action else R.string.onboarding_next
                ),
                onPrimary = { if (canRequestTile) requestTile(context, viewModel::next) else viewModel.next() },
                secondaryLabel = if (canRequestTile) stringResource(R.string.onboarding_later) else null,
                onSecondary = viewModel::next
            ) {
                Text(
                    stringResource(
                        if (canRequestTile) R.string.onboarding_tile_hint else R.string.settings_tile_hint
                    ),
                    style = AppType.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant
                )
            }
        }

        OnboardingStep.DONE -> StepLayout(
            stepNumber = null,
            icon = R.drawable.ic_onboarding_done,
            title = stringResource(R.string.onboarding_done_title),
            text = stringResource(R.string.onboarding_done_text),
            primaryLabel = stringResource(R.string.home_record_area),
            onPrimary = { viewModel.complete { onFinished(true) } },
            showRecordingDot = true,
            secondaryLabel = stringResource(R.string.onboarding_done_home),
            onSecondary = { viewModel.complete { onFinished(false) } }
        )
    }
}

/** Shared layout of a setup step: progress, illustration, title, text, extra content, actions. */
@Composable
private fun StepLayout(
    stepNumber: Int?,
    @DrawableRes icon: Int,
    title: String,
    text: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    showRecordingDot: Boolean = false,
    secondaryLabel: String? = null,
    onSecondary: () -> Unit = {},
    extra: @Composable () -> Unit = {}
) {
    val colors = AppTheme.colors
    Scaffold(containerColor = colors.background) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(Spacing.l)) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.l)
            ) {
                StepProgress(stepNumber)
                Box(
                    Modifier.fillMaxWidth().height(160.dp).background(colors.primaryContainer, AppShapes.card),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(icon),
                        contentDescription = null,
                        modifier = Modifier.size(72.dp),
                        tint = colors.accent
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Text(title, style = AppType.headline, color = colors.onBackground)
                    Text(text, style = AppType.body, color = colors.onSurfaceVariant)
                }
                extra()
            }
            Spacer(Modifier.height(Spacing.m))
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                PrimaryButton(text = primaryLabel, onClick = onPrimary, showRecordingDot = showRecordingDot)
                if (secondaryLabel != null) TextAction(text = secondaryLabel, onClick = onSecondary)
            }
        }
    }
}

@Composable
private fun StepProgress(stepNumber: Int?) {
    val colors = AppTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(
            if (stepNumber == null) {
                stringResource(R.string.onboarding_complete)
            } else {
                stringResource(R.string.onboarding_step, stepNumber, SETUP_STEPS)
            },
            style = AppType.bodySmall.copy(fontWeight = FontWeight.Bold),
            color = colors.onSurfaceVariant
        )
        if (stepNumber != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                repeat(SETUP_STEPS) { index ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(4.dp)
                            .background(if (index < stepNumber) colors.primary else colors.outline, AppShapes.round)
                    )
                }
            }
        }
    }
}

private fun requestTile(context: Context, onResult: () -> Unit) {
    if (Build.VERSION.SDK_INT < 33) {
        onResult()
        return
    }
    val statusBarManager = context.getSystemService(StatusBarManager::class.java)
    statusBarManager.requestAddTileService(
        ComponentName(context, RecordTileService::class.java),
        context.getString(R.string.app_name),
        PlatformIcon.createWithResource(context, R.drawable.ic_tile),
        context.mainExecutor
    ) { onResult() }
}
