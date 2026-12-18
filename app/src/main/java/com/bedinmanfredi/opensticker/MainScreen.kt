package com.bedinmanfredi.opensticker

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bedinmanfredi.opensticker.home.HomeScreen
import com.bedinmanfredi.opensticker.home.HomeViewModel
import com.bedinmanfredi.opensticker.home.TourStep
import com.bedinmanfredi.opensticker.onboarding.FrameDemoScreen
import com.bedinmanfredi.opensticker.onboarding.OnboardingActivity
import com.bedinmanfredi.opensticker.onboarding.PreviewDemoScreen
import com.bedinmanfredi.opensticker.packs.PacksScreen
import com.bedinmanfredi.opensticker.recordings.RecordingsScreen
import com.bedinmanfredi.opensticker.ui.components.AppDialog
import com.bedinmanfredi.opensticker.ui.components.BottomBar
import com.bedinmanfredi.opensticker.ui.components.BottomBarItem
import com.bedinmanfredi.opensticker.ui.components.SpotlightOverlay
import com.bedinmanfredi.opensticker.ui.theme.AppTheme

enum class MainTab { RECORD, STICKERS, RECORDINGS }

/** Root of the app: the three sections with the bottom bar, plus setup, tour and update notice on top. */
@Composable
fun MainScreen(viewModel: HomeViewModel = viewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(MainTab.RECORD) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    val notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.refresh() }

    LaunchedEffect(state.onboardingDone) {
        if (!state.onboardingDone) context.startActivity(Intent(context, OnboardingActivity::class.java))
    }
    // Coming back to the Record section: what it shows may have changed in the others
    // (e.g. the last recording was deleted).
    LaunchedEffect(tab) {
        if (tab == MainTab.RECORD) viewModel.refresh()
    }
    // The tour walks through the sections, and leaves the app on the first one when it ends.
    var tourRunning by remember { mutableStateOf(false) }
    LaunchedEffect(state.tourStep) {
        when (state.tourStep) {
            TourStep.STICKERS -> tab = MainTab.STICKERS
            TourStep.RECORDINGS -> tab = MainTab.RECORDINGS
            null -> if (tourRunning) tab = MainTab.RECORD
            else -> tab = MainTab.RECORD
        }
        tourRunning = state.tourStep != null
    }

    // Bounds of the elements the tour points at, in root coordinates.
    val tourTargets = remember { mutableStateMapOf<TourStep, Rect>() }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = AppTheme.colors.background,
            bottomBar = {
                BottomBar(
                    listOf(
                        BottomBarItem(
                            icon = R.drawable.ic_tab_record,
                            label = stringResource(R.string.tab_record),
                            selected = tab == MainTab.RECORD,
                            onClick = { tab = MainTab.RECORD }
                        ),
                        BottomBarItem(
                            icon = R.drawable.ic_tab_stickers,
                            label = stringResource(R.string.tab_stickers),
                            selected = tab == MainTab.STICKERS,
                            onClick = { tab = MainTab.STICKERS },
                            modifier = Modifier.onGloballyPositioned {
                                tourTargets[TourStep.STICKERS] = it.boundsInRoot()
                            }
                        ),
                        BottomBarItem(
                            icon = R.drawable.ic_tab_recordings,
                            label = stringResource(R.string.tab_recordings),
                            selected = tab == MainTab.RECORDINGS,
                            onClick = { tab = MainTab.RECORDINGS },
                            modifier = Modifier.onGloballyPositioned {
                                tourTargets[TourStep.RECORDINGS] = it.boundsInRoot()
                            }
                        )
                    )
                )
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (tab) {
                    MainTab.RECORD -> HomeScreen(
                        state = state,
                        loadThumbnail = viewModel::recordingThumbnail,
                        onRequestNotifications = {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        },
                        recordButtonModifier = Modifier.onGloballyPositioned {
                            tourTargets[TourStep.RECORD] = it.boundsInRoot()
                        },
                        galleryButtonModifier = Modifier.onGloballyPositioned {
                            tourTargets[TourStep.GALLERY] = it.boundsInRoot()
                        }
                    )
                    MainTab.STICKERS -> PacksScreen()
                    MainTab.RECORDINGS -> RecordingsScreen()
                }
            }
        }

        // After a crash: offer its details, to pass on to whoever maintains the app.
        val crashReport = state.crashReport
        if (crashReport != null && state.onboardingDone && state.tourStep == null) {
            val copy = {
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard.setPrimaryClip(ClipData.newPlainText("OpenSticker", crashReport))
                Toast.makeText(context, R.string.crash_copied, Toast.LENGTH_LONG).show()
                viewModel.dismissCrash()
            }
            if (state.canSendCrash) {
                AppDialog(
                    title = stringResource(R.string.crash_title),
                    text = stringResource(R.string.crash_text_send),
                    confirmLabel = stringResource(
                        if (state.sendingCrash) R.string.crash_sending else R.string.crash_send
                    ),
                    onConfirm = {
                        viewModel.sendCrash { sent ->
                            val message = if (sent) R.string.crash_sent else R.string.crash_send_failed
                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        }
                    },
                    dismissLabel = stringResource(R.string.crash_close),
                    onDismiss = viewModel::dismissCrash,
                    secondaryLabel = stringResource(R.string.crash_copy),
                    onSecondary = copy
                )
            } else {
                AppDialog(
                    title = stringResource(R.string.crash_title),
                    text = stringResource(R.string.crash_text),
                    confirmLabel = stringResource(R.string.crash_copy),
                    onConfirm = copy,
                    dismissLabel = stringResource(R.string.crash_close),
                    onDismiss = viewModel::dismissCrash
                )
            }
        }

        // The update pop-up waits for setup and tour to be out of the way.
        val update = state.availableUpdate
        if (update != null && crashReport == null && state.onboardingDone && state.tourStep == null) {
            AppDialog(
                title = stringResource(R.string.update_title),
                text = stringResource(R.string.update_text, update.versionName),
                confirmLabel = stringResource(R.string.update_download),
                onConfirm = {
                    viewModel.dismissUpdate()
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.downloadUrl)))
                    } catch (_: Exception) {
                        Toast.makeText(context, R.string.update_open_failed, Toast.LENGTH_LONG).show()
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
                TourStep.GALLERY -> SpotlightOverlay(
                    target = tourTargets[TourStep.GALLERY],
                    title = stringResource(R.string.tour_gallery_title),
                    text = stringResource(R.string.tour_gallery_text),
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
                TourStep.PREVIEW_DEMO -> PreviewDemoScreen(
                    counter = counter,
                    onNext = viewModel::nextTourStep,
                    onSkip = viewModel::endTour
                )
                TourStep.STICKERS -> SpotlightOverlay(
                    target = tourTargets[TourStep.STICKERS],
                    title = stringResource(R.string.tour_pack_title),
                    text = stringResource(R.string.tour_pack_text),
                    counter = counter,
                    nextLabel = stringResource(R.string.tour_next),
                    onNext = viewModel::nextTourStep,
                    skipLabel = stringResource(R.string.tour_skip),
                    onSkip = viewModel::endTour
                )
                TourStep.RECORDINGS -> SpotlightOverlay(
                    target = tourTargets[TourStep.RECORDINGS],
                    title = stringResource(R.string.tour_recordings_title),
                    text = stringResource(R.string.tour_recordings_text),
                    counter = counter,
                    nextLabel = stringResource(R.string.tour_done),
                    onNext = viewModel::nextTourStep
                )
            }
        }
    }
}
