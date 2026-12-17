package com.bedinmanfredi.clipsticker.home

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bedinmanfredi.clipsticker.R
import com.bedinmanfredi.clipsticker.onboarding.FrameDemoScreen
import com.bedinmanfredi.clipsticker.onboarding.OnboardingActivity
import com.bedinmanfredi.clipsticker.preview.PreviewActivity
import com.bedinmanfredi.clipsticker.recording.ProjectionRequestActivity
import com.bedinmanfredi.clipsticker.settings.SettingsActivity
import com.bedinmanfredi.clipsticker.sticker.StickerPack
import com.bedinmanfredi.clipsticker.sticker.StickerPackRepository
import com.bedinmanfredi.clipsticker.sticker.WhatsApp
import com.bedinmanfredi.clipsticker.ui.components.ClipCard
import com.bedinmanfredi.clipsticker.ui.components.ClipDialog
import com.bedinmanfredi.clipsticker.ui.components.FileImage
import com.bedinmanfredi.clipsticker.ui.components.IconAction
import com.bedinmanfredi.clipsticker.ui.components.ListRow
import com.bedinmanfredi.clipsticker.ui.components.PrimaryButton
import com.bedinmanfredi.clipsticker.ui.components.SecondaryButton
import com.bedinmanfredi.clipsticker.ui.components.SectionHeader
import com.bedinmanfredi.clipsticker.ui.components.SpotlightOverlay
import com.bedinmanfredi.clipsticker.ui.components.TextAction
import com.bedinmanfredi.clipsticker.ui.theme.ClipShapes
import com.bedinmanfredi.clipsticker.ui.theme.ClipTheme
import com.bedinmanfredi.clipsticker.ui.theme.ClipType
import com.bedinmanfredi.clipsticker.ui.theme.Spacing
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun HomeScreen(viewModel: HomeViewModel = viewModel()) {
    val context = LocalContext.current
    val colors = ClipTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    val notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.refresh() }
    val whatsAppLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            WhatsApp.validationError(result.resultCode, result.data)?.let { reason ->
                toast(context, context.getString(R.string.common_whatsapp_rejected, reason))
            }
        }

    LaunchedEffect(state.onboardingDone) {
        if (!state.onboardingDone) context.startActivity(Intent(context, OnboardingActivity::class.java))
    }

    // Bounds of the elements the tour points at, in root coordinates.
    val tourTargets = remember { mutableStateMapOf<TourStep, Rect>() }

    Box(Modifier.fillMaxSize()) {
        HomeContent(
            state = state,
            viewModel = viewModel,
            tourTargets = tourTargets,
            onRequestNotifications = { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
            onAddToWhatsApp = { pack ->
                val intent = WhatsApp.addPackIntent(context, pack)
                if (intent == null) {
                    toast(context, context.getString(R.string.common_whatsapp_not_installed))
                } else {
                    try {
                        whatsAppLauncher.launch(intent)
                    } catch (_: Exception) {
                        toast(context, context.getString(R.string.common_whatsapp_open_failed))
                    }
                }
            }
        )

        // The update pop-up waits for setup and tour to be out of the way.
        val update = state.availableUpdate
        if (update != null && state.onboardingDone && state.tourStep == null) {
            ClipDialog(
                title = stringResource(R.string.update_title),
                text = stringResource(R.string.update_text, update.versionName),
                confirmLabel = stringResource(R.string.update_download),
                onConfirm = {
                    viewModel.dismissUpdate()
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.downloadUrl)))
                    } catch (_: Exception) {
                        toast(context, context.getString(R.string.update_open_failed))
                    }
                },
                dismissLabel = stringResource(R.string.update_later),
                onDismiss = viewModel::dismissUpdate
            )
        }

        val tourStep = state.tourStep
        if (tourStep != null) {
            val counter = stringResource(R.string.tour_counter, tourStep.ordinal + 1, TourStep.entries.size)
            when (tourStep) {
                TourStep.RECORD -> SpotlightOverlay(
                    target = tourTargets[TourStep.RECORD],
                    title = stringResource(R.string.tour_record_title),
                    text = stringResource(R.string.tour_record_text),
                    counter = counter,
                    nextLabel = stringResource(R.string.tour_next),
                    onNext = viewModel::nextTourStep,
                    skipLabel = stringResource(R.string.tour_skip),
                    onSkip = viewModel::endTour
                )
                TourStep.FRAME_DEMO -> FrameDemoScreen(
                    counter = counter,
                    onNext = viewModel::nextTourStep,
                    onSkip = viewModel::endTour
                )
                TourStep.PACK -> SpotlightOverlay(
                    target = tourTargets[TourStep.PACK],
                    title = stringResource(R.string.tour_pack_title),
                    text = stringResource(R.string.tour_pack_text),
                    counter = counter,
                    nextLabel = stringResource(R.string.tour_done),
                    onNext = viewModel::nextTourStep
                )
            }
        }
    }
}

@Composable
private fun HomeContent(
    state: HomeUiState,
    viewModel: HomeViewModel,
    tourTargets: MutableMap<TourStep, Rect>,
    onRequestNotifications: () -> Unit,
    onAddToWhatsApp: (StickerPack) -> Unit
) {
    val context = LocalContext.current
    val colors = ClipTheme.colors
    Scaffold(containerColor = colors.background) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.l)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(28.dp).background(colors.primary, ClipShapes.button))
                    Spacer(Modifier.size(10.dp))
                    Text(
                        stringResource(R.string.app_name),
                        style = ClipType.headline.copy(fontSize = 24.sp),
                        color = colors.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                    IconAction(
                        painter = painterResource(R.drawable.ic_settings),
                        contentDescription = stringResource(R.string.home_settings),
                        onClick = { context.startActivity(Intent(context, SettingsActivity::class.java)) }
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                    Column {
                        Text(
                            stringResource(R.string.home_headline_first),
                            style = ClipType.display,
                            color = colors.onBackground
                        )
                        Text(
                            stringResource(R.string.home_headline_second),
                            style = ClipType.display,
                            color = colors.accent
                        )
                    }
                    PrimaryButton(
                        text = stringResource(R.string.home_record_area),
                        onClick = { context.startActivity(Intent(context, ProjectionRequestActivity::class.java)) },
                        modifier = Modifier.onGloballyPositioned { tourTargets[TourStep.RECORD] = it.boundsInRoot() },
                        enabled = state.overlayGranted,
                        showRecordingDot = state.overlayGranted
                    )
                }
            }

            if (!state.overlayGranted) {
                item {
                    SetupCard(
                        text = stringResource(R.string.home_overlay_permission_text),
                        action = stringResource(R.string.common_grant)
                    ) {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    }
                }
            }
            if (!state.notificationsGranted) {
                item {
                    SetupCard(
                        text = stringResource(R.string.home_notifications_text),
                        action = stringResource(R.string.common_allow),
                        onClick = onRequestNotifications
                    )
                }
            }

            if (state.packs.isEmpty()) {
                item {
                    ClipCard(
                        modifier = Modifier.onGloballyPositioned { tourTargets[TourStep.PACK] = it.boundsInRoot() }
                    ) {
                        SectionHeader(
                            title = stringResource(R.string.home_pack_title),
                            trailing = stringResource(R.string.format_count_of, 0, StickerPackRepository.MAX_PER_PACK)
                        )
                        Text(
                            stringResource(R.string.home_stickers_empty),
                            style = ClipType.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }
            itemsIndexed(state.packs, key = { _, packItem -> packItem.pack.id }) { index, packItem ->
                PackCard(
                    item = packItem,
                    loadThumbnail = viewModel::stickerThumbnail,
                    modifier = if (index == 0) {
                        Modifier.onGloballyPositioned { tourTargets[TourStep.PACK] = it.boundsInRoot() }
                    } else {
                        Modifier
                    },
                    onAddToWhatsApp = { onAddToWhatsApp(packItem.pack) }
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    SectionHeader(title = stringResource(R.string.home_recordings_title))
                    if (state.recordings.isEmpty()) {
                        Text(
                            stringResource(R.string.home_recordings_empty),
                            style = ClipType.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    state.recordings.forEach { recording ->
                        RecordingRow(recording, viewModel::recordingThumbnail) {
                            context.startActivity(
                                Intent(context, PreviewActivity::class.java)
                                    .putExtra(PreviewActivity.EXTRA_PATH, recording.file.path)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupCard(text: String, action: String, onClick: () -> Unit) {
    ClipCard {
        Text(text, style = ClipType.bodySmall, color = ClipTheme.colors.onSurfaceVariant)
        TextAction(text = action, onClick = onClick)
    }
}

@Composable
private fun PackCard(
    item: PackItem,
    loadThumbnail: (File) -> Bitmap?,
    modifier: Modifier = Modifier,
    onAddToWhatsApp: () -> Unit
) {
    ClipCard(modifier = modifier) {
        SectionHeader(
            title = if (item.pack.index == 1) stringResource(R.string.home_pack_title) else item.pack.name,
            trailing = stringResource(R.string.format_count_of, item.count, StickerPackRepository.MAX_PER_PACK)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            repeat(HomeViewModel.THUMBNAILS_PER_PACK) { index ->
                FileImage(
                    file = item.latestStickers.getOrNull(index),
                    loader = loadThumbnail,
                    modifier = Modifier.weight(1f).aspectRatio(1f)
                )
            }
        }
        if (item.count < StickerPackRepository.MIN_PER_PACK) {
            Text(
                stringResource(
                    R.string.home_pack_missing,
                    StickerPackRepository.MIN_PER_PACK,
                    StickerPackRepository.MIN_PER_PACK - item.count
                ),
                style = ClipType.bodySmall,
                color = ClipTheme.colors.onSurfaceVariant
            )
        }
        SecondaryButton(
            text = stringResource(R.string.common_add_to_whatsapp),
            onClick = onAddToWhatsApp,
            enabled = item.canAddToWhatsApp
        )
    }
}

@Composable
private fun RecordingRow(recording: RecordingItem, loadThumbnail: (File) -> Bitmap?, onOpen: () -> Unit) {
    val date = remember(recording.lastModified) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(recording.lastModified))
    }
    val detail = stringResource(
        R.string.format_detail_pair,
        stringResource(R.string.format_seconds, recording.durationMs / 1000f),
        stringResource(R.string.format_megabytes, recording.sizeBytes / 1_048_576f)
    )
    ClipCard(contentPadding = 12.dp, onClick = onOpen) {
        ListRow(
            title = date,
            detail = detail,
            leading = {
                FileImage(
                    file = recording.file,
                    loader = loadThumbnail,
                    modifier = Modifier.size(44.dp),
                    shape = ClipShapes.button,
                    contentScale = ContentScale.Crop
                )
            },
            trailing = { TextAction(text = stringResource(R.string.home_recording_open), onClick = onOpen) }
        )
    }
}

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
}
