package com.bedinmanfredi.clipsticker.settings

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bedinmanfredi.clipsticker.R
import com.bedinmanfredi.clipsticker.data.ThemeMode
import com.bedinmanfredi.clipsticker.recording.ClipTileService
import com.bedinmanfredi.clipsticker.ui.components.ClipCard
import com.bedinmanfredi.clipsticker.ui.components.ListRow
import com.bedinmanfredi.clipsticker.ui.components.ScreenHeader
import com.bedinmanfredi.clipsticker.ui.components.SectionHeader
import com.bedinmanfredi.clipsticker.ui.components.SegmentedControl
import com.bedinmanfredi.clipsticker.ui.components.TextAction
import com.bedinmanfredi.clipsticker.ui.theme.ClipTheme
import com.bedinmanfredi.clipsticker.ui.theme.ClipType
import com.bedinmanfredi.clipsticker.ui.theme.Spacing

@Composable
fun SettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = viewModel()) {
    val context = LocalContext.current
    val colors = ClipTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    val notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.refresh() }

    Scaffold(containerColor = colors.background) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.l)
        ) {
            ScreenHeader(title = stringResource(R.string.settings_title), onBack = onBack)

            ClipCard {
                SectionHeader(title = stringResource(R.string.settings_theme))
                SegmentedControl(
                    options = listOf(
                        ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
                        ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                        ThemeMode.DARK to stringResource(R.string.settings_theme_dark)
                    ),
                    selected = state.themeMode,
                    onSelect = viewModel::setThemeMode
                )
            }

            ClipCard {
                SectionHeader(title = stringResource(R.string.settings_setup))
                HorizontalDivider(color = colors.outline)
                ListRow(
                    title = stringResource(R.string.settings_overlay_title),
                    detail = stringResource(
                        if (state.overlayGranted) {
                            R.string.settings_overlay_granted
                        } else {
                            R.string.settings_overlay_missing
                        }
                    ),
                    trailing = {
                        if (state.overlayGranted) {
                            StatusLabel(stringResource(R.string.settings_status_on))
                        } else {
                            TextAction(text = stringResource(R.string.common_grant), onClick = {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            })
                        }
                    }
                )
                HorizontalDivider(color = colors.outline)
                ListRow(
                    title = stringResource(R.string.settings_notifications_title),
                    detail = stringResource(R.string.settings_notifications_text),
                    trailing = {
                        if (state.notificationsGranted) {
                            StatusLabel(stringResource(R.string.settings_status_on))
                        } else {
                            TextAction(text = stringResource(R.string.common_allow), onClick = {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            })
                        }
                    }
                )
                HorizontalDivider(color = colors.outline)
                if (Build.VERSION.SDK_INT >= 33) {
                    ListRow(
                        title = stringResource(R.string.settings_tile_title),
                        detail = stringResource(R.string.settings_tile_text),
                        trailing = {
                            TextAction(text = stringResource(R.string.settings_tile_add), onClick = {
                                requestTile(context)
                            })
                        }
                    )
                } else {
                    ListRow(
                        title = stringResource(R.string.settings_tile_title),
                        detail = stringResource(R.string.settings_tile_hint)
                    )
                }
            }

            ClipCard {
                SectionHeader(title = stringResource(R.string.settings_help))
                HorizontalDivider(color = colors.outline)
                ListRow(
                    title = stringResource(R.string.settings_tour_title),
                    detail = stringResource(R.string.settings_tour_text),
                    trailing = {
                        TextAction(text = stringResource(R.string.settings_tour_action), onClick = {
                            viewModel.replayTour(onBack)
                        })
                    }
                )
            }

            ClipCard {
                SectionHeader(title = stringResource(R.string.settings_app))
                HorizontalDivider(color = colors.outline)
                ListRow(
                    title = stringResource(R.string.settings_language_title),
                    detail = stringResource(R.string.settings_language_text)
                )
            }

            Text(
                stringResource(R.string.settings_version, state.versionName),
                style = ClipType.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun StatusLabel(text: String) {
    Text(
        text,
        style = ClipType.bodySmall.copy(fontWeight = FontWeight.Bold),
        color = ClipTheme.colors.onSurfaceVariant
    )
}

private fun requestTile(context: Context) {
    if (Build.VERSION.SDK_INT < 33) return
    val statusBarManager = context.getSystemService(StatusBarManager::class.java)
    statusBarManager.requestAddTileService(
        ComponentName(context, ClipTileService::class.java),
        context.getString(R.string.app_name),
        Icon.createWithResource(context, R.drawable.ic_tile),
        context.mainExecutor
    ) { result ->
        val message = when (result) {
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> R.string.settings_tile_added
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> R.string.settings_tile_already_added
            else -> null
        }
        message?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
}
