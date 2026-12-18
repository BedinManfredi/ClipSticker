package com.bedinmanfredi.opensticker.recording

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.service.quicksettings.TileService
import android.util.DisplayMetrics
import android.view.Display
import android.widget.Toast
import androidx.annotation.StringRes
import com.bedinmanfredi.opensticker.MainActivity
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.data.RecordingRepository
import com.bedinmanfredi.opensticker.preview.PreviewActivity
import java.io.File

class RecorderService :
    Service(),
    OverlayController.Listener {

    enum class State { IDLE, SELECTING, RECORDING, FINISHING }

    companion object {
        private const val ACTION_START = "start"
        private const val ACTION_STOP = "stop"
        private const val ACTION_CANCEL = "cancel"
        private const val EXTRA_CODE = "code"
        private const val EXTRA_DATA = "data"
        private const val CHANNEL = "recording"
        private const val NOTIFICATION_ID = 1
        private const val READY_NOTIFICATION_ID = 2
        private const val CAPTURE_START_DELAY_MS = 300L
        private const val QUICK_REFRESH_MS = 1_000L
        private const val MAX_QUICK_REFRESHES = 3
        private const val REFRESH_BACKOFF_MS = 1_200L

        @Volatile
        var state: State = State.IDLE
            private set

        val isRunning: Boolean get() = state != State.IDLE

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, RecorderService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_CODE, resultCode)
                .putExtra(EXTRA_DATA, data)
            context.startForegroundService(intent)
        }

        /** Stop from the Quick Settings tile: recording → stop and save, selecting → cancel. */
        fun stopFromTile(context: Context) {
            context.startService(Intent(context, RecorderService::class.java).setAction(ACTION_STOP))
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var overlay: OverlayController? = null
    private var recorder: ScreenCropRecorder? = null
    private var areaDetector: AreaDetector? = null

    /** Times in a row the found areas had to be refreshed right after being shown. */
    private var quickRefreshes = 0
    private var screenW = 0
    private var screenH = 0
    private var densityDpi = 0

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            main.post {
                when (state) {
                    State.RECORDING -> finishRecording()
                    State.SELECTING -> cleanup()
                    // A photo in progress cannot complete without the capture.
                    State.FINISHING -> if (recorder == null) cleanup()
                    else -> Unit
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> handleStart(intent)
            ACTION_STOP -> when (state) {
                State.RECORDING -> finishRecording()
                State.SELECTING -> cleanup()
                else -> Unit
            }
            ACTION_CANCEL -> if (state == State.SELECTING) cleanup()
        }
        return START_NOT_STICKY
    }

    private fun handleStart(intent: Intent) {
        if (state != State.IDLE) return
        createChannel()
        startForeground(
            NOTIFICATION_ID,
            notification(recording = false),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        )
        val code = intent.getIntExtra(EXTRA_CODE, 0)
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_DATA)
        }
        if (data == null) {
            cleanup()
            return
        }
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val mp = try {
            mpm.getMediaProjection(code, data)
        } catch (e: Exception) {
            null
        }
        if (mp == null) {
            toast(R.string.recording_error_permission)
            cleanup()
            return
        }
        mp.registerCallback(projectionCallback, main)
        projection = mp

        readScreen()
        val ov = OverlayController(this, screenW, screenH, this).also { it.show() }
        overlay = ov
        state = State.SELECTING
        // Lets the "auto" button offer videos and pictures as ready-made areas. It starts capturing
        // the screen only when that button is used.
        areaDetector = AreaDetector(mp, screenW, screenH, densityDpi, ov.minAreaSide, ov.minPictureSide)
        refreshTile()
    }

    @Suppress("DEPRECATION")
    private fun readScreen() {
        val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val metrics = DisplayMetrics()
        display.getRealMetrics(metrics)
        screenW = metrics.widthPixels
        screenH = metrics.heightPixels
        densityDpi = metrics.densityDpi
    }

    // --- OverlayController.Listener ---

    override fun onRecordClicked(areas: List<Rect>?) {
        if (state != State.SELECTING) return
        val ov = overlay ?: return
        val mp = projection ?: return

        // Areas aligned to multiples of 16 and to a size the encoder supports. The frame alone
        // can still be moved while recording; several areas are fixed where they are.
        val crops: List<() -> Rect>
        val sizes: List<Pair<Int, Int>>
        try {
            if (areas == null) {
                val r = ov.rect
                val cropW = maxOf(16, (r.width() / 16) * 16)
                val cropH = maxOf(16, (r.height() / 16) * 16)
                ov.lockSize(cropW, cropH)
                crops = listOf({ ov.rect })
                sizes = listOf(ScreenCropRecorder.outputSize(cropW, cropH))
            } else {
                val aligned = areas.map { area ->
                    val cropW = maxOf(16, (area.width() / 16) * 16)
                    val cropH = maxOf(16, (area.height() / 16) * 16)
                    Rect(area.left, area.top, area.left + cropW, area.top + cropH)
                }
                crops = aligned.map { area -> { area } }
                sizes = aligned.map { ScreenCropRecorder.outputSize(it.width(), it.height()) }
            }
        } catch (e: Exception) {
            toast(R.string.recording_error_encoder)
            return
        }

        val files = RecordingRepository(this).newFiles(crops.size, photo = false)
        val targets = crops.indices.map { index ->
            ScreenCropRecorder.Target(sizes[index].first, sizes[index].second, files[index], crops[index])
        }
        areaDetector?.stopWatching()
        val capture = areaDetector?.handOver()
        areaDetector = null
        val withAudio = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val rec = ScreenCropRecorder(mp, screenW, screenH, densityDpi, targets, capture, withAudio)
        recorder = rec
        state = State.RECORDING
        if (areas == null) ov.setRecording(true) else ov.showRecordingAreas(areas)
        updateNotification(recording = true)
        refreshTile()
        rec.start {
            toast(R.string.recording_error_generic)
            recorder = null
            cleanup()
        }
    }

    override fun onStopClicked() {
        if (state == State.RECORDING) finishRecording()
    }

    override fun onCloseClicked() {
        if (state == State.SELECTING) cleanup()
    }

    override fun onOverlayMoved() {
        areaDetector?.restart()
        areaDetector?.stopWatching()
    }

    /** Photo of the areas: the overlay is hidden, the screen is read clean, the pictures open in the preview. */
    override fun onPhotoClicked(areas: List<Rect>) {
        if (state != State.SELECTING) return
        val ov = overlay ?: return
        val detector = areaDetector
        detector?.stopWatching()
        val justStarted = detector != null && !detector.isStarted
        if (detector == null || (justStarted && !detector.start())) {
            areaDetector = null
            toast(R.string.recording_error_photo)
            ov.restoreAfterPhoto()
            return
        }
        state = State.FINISHING
        refreshTile()
        detector.capture(areas, if (justStarted) CAPTURE_START_DELAY_MS else 0L) { pictures ->
            if (state != State.FINISHING) {
                pictures?.forEach { it.recycle() }
                return@capture
            }
            if (pictures == null) {
                toast(R.string.recording_error_photo)
                state = State.SELECTING
                refreshTile()
                ov.restoreAfterPhoto()
                return@capture
            }
            val files = RecordingRepository(this).newFiles(pictures.size, photo = true)
            Thread {
                val saved = ArrayList<File>()
                pictures.forEachIndexed { index, picture ->
                    val ok = try {
                        files[index].outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    } catch (_: Exception) {
                        false
                    }
                    picture.recycle()
                    if (ok) saved += files[index] else files[index].delete()
                }
                main.post {
                    if (state != State.FINISHING) return@post
                    if (saved.isNotEmpty()) openPreview(saved) else toast(R.string.recording_error_photo)
                    cleanup()
                }
            }.start()
        }
    }

    override fun onAutoRequested() {
        quickRefreshes = 0
        findAreas(whenStill = false)
    }

    /**
     * Finds the areas and shows them; then, if the page underneath is scrolled, takes them away
     * and finds them again once it stops.
     */
    private fun findAreas(whenStill: Boolean) {
        val detector = areaDetector
        val justStarted = detector != null && !detector.isStarted
        if (detector == null || (justStarted && !detector.start())) {
            areaDetector = null
            overlay?.showFoundAreas(emptyList())
            return
        }
        // A capture that has just started needs a moment before its first picture arrives. Areas
        // that keep being refreshed right after they appear (a long fling, or something that never
        // stops moving) are shown less often, but the page is always kept under watch.
        val extraDelayMs = when {
            justStarted -> CAPTURE_START_DELAY_MS
            quickRefreshes >= MAX_QUICK_REFRESHES -> REFRESH_BACKOFF_MS
            else -> 0L
        }
        detector.findNow(whenStill, extraDelayMs) { areas ->
            if (state != State.SELECTING) return@findNow
            val black = areas.isEmpty() && detector.screenLooksBlack
            val covered = overlay?.showFoundAreas(areas, black) ?: return@findNow
            val shownAt = SystemClock.elapsedRealtime()
            detector.watchPage(covered) {
                quickRefreshes =
                    if (SystemClock.elapsedRealtime() - shownAt < QUICK_REFRESH_MS) quickRefreshes + 1 else 0
                if (overlay?.clearFoundAreas() == true) findAreas(whenStill = true)
            }
        }
    }

    // ---

    private fun finishRecording() {
        if (state != State.RECORDING) return
        state = State.FINISHING
        overlay?.setBusy()
        refreshTile()
        val rec = recorder ?: run {
            cleanup()
            return
        }
        rec.stop { files ->
            recorder = null
            if (files.isNotEmpty()) openPreview(files) else toast(R.string.recording_error_empty)
            cleanup()
        }
    }

    /** Opens the preview on the first of the [files]; with several, it then goes through them one at a time. */
    private fun openPreview(files: List<File>) {
        val file = files.first()
        // The preview opens on top of the home screen of the app and of nothing else: whatever
        // was open before (an earlier preview, a pack) is closed, so "back" leads to the home.
        val home = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val preview = Intent(this, PreviewActivity::class.java)
            .putExtra(PreviewActivity.EXTRA_PATH, file.path)
            .putExtra(PreviewActivity.EXTRA_FRESH, true)
        if (files.size > 1) preview.putExtra(PreviewActivity.EXTRA_BATCH, files.map { it.path }.toTypedArray())
        val screens = arrayOf(home, preview)
        // The overlay is still visible, so starting an activity from the service is allowed.
        try {
            startActivities(screens)
        } catch (_: Exception) {
        }
        // Fallback notification, in case the system blocks the automatic launch.
        val pi = PendingIntent.getActivities(
            this,
            file.hashCode(),
            screens,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(getString(R.string.recording_ready_title))
            .setContentText(getString(R.string.recording_ready_text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(READY_NOTIFICATION_ID, n)
    }

    private fun cleanup() {
        overlay?.dismiss()
        overlay = null
        recorder = null
        areaDetector?.release()
        areaDetector = null
        projection?.let {
            it.unregisterCallback(projectionCallback)
            try {
                it.stop()
            } catch (_: Exception) {}
        }
        projection = null
        state = State.IDLE
        refreshTile()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (state != State.IDLE) {
            overlay?.dismiss()
            areaDetector?.release()
            areaDetector = null
            projection?.stop()
            state = State.IDLE
            refreshTile()
        }
        super.onDestroy()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    getString(R.string.recording_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
    }

    private fun notification(recording: Boolean): Notification {
        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, RecorderService::class.java).setAction(if (recording) ACTION_STOP else ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(
                getString(
                    if (recording) {
                        R.string.recording_notification_recording_title
                    } else {
                        R.string.recording_notification_selecting_title
                    }
                )
            )
            .setContentText(
                getString(
                    if (recording) {
                        R.string.recording_notification_recording_text
                    } else {
                        R.string.recording_notification_selecting_text
                    }
                )
            )
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    null,
                    getString(if (recording) R.string.recording_action_stop else R.string.recording_action_cancel),
                    stopIntent
                ).build()
            )
            .build()
    }

    private fun updateNotification(recording: Boolean) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(recording))
    }

    private fun refreshTile() {
        try {
            TileService.requestListeningState(this, ComponentName(this, RecordTileService::class.java))
        } catch (_: Exception) {
        }
    }

    private fun toast(@StringRes message: Int) {
        main.post { Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show() }
    }
}
