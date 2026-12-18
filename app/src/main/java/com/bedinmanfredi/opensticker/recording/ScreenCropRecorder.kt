package com.bedinmanfredi.opensticker.recording

import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * Captures the whole screen into a SurfaceTexture and, for each of the [targets], draws into its
 * own H.264 encoder only the rectangle its [Target.crop] returns. The rectangle is read on every
 * frame, so a frame can be moved while recording. Several targets give several videos of the same
 * moment, all as long as each other, with the same sound.
 */
class ScreenCropRecorder(
    private val projection: MediaProjection,
    private val screenW: Int,
    private val screenH: Int,
    private val densityDpi: Int,
    targets: List<Target>,
    /** Screen capture already running (started while choosing the area), or null to start one. */
    private val existingDisplay: VirtualDisplay?,
    /** Also record what the phone is playing (needs the record-audio permission). */
    private val captureAudio: Boolean
) {
    /** One video to make: its size, its file and the part of the screen that goes into it. */
    class Target(val outW: Int, val outH: Int, val file: File, val crop: () -> Rect)

    /** A target with what is needed to encode and write it. */
    private class Output(val target: Target) {
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        var trackIndex = -1
        var audioTrackIndex = -1
        var muxerStarted = false
        var frames = 0
        var ok = false
        val bufferInfo = MediaCodec.BufferInfo()
    }

    private val outputs = targets.map { Output(it) }

    companion object {
        private const val TAG = "ScreenCropRecorder"
        private const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC
        private const val EGL_RECORDABLE_ANDROID = 0x3142

        private const val VERTEX_SHADER = """
            attribute vec4 aPos;
            attribute vec2 aTex;
            uniform mat4 uSt;
            uniform vec4 uCrop;
            varying vec2 vTex;
            void main() {
                gl_Position = aPos;
                vec2 t = uCrop.xy + aTex * uCrop.zw;
                vTex = (uSt * vec4(t, 0.0, 1.0)).xy;
            }
        """
        private const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTex;
            uniform samplerExternalOES sTex;
            void main() {
                gl_FragColor = texture2D(sTex, vTex);
            }
        """

        /** Output size supported by the encoder: multiple of 16, long side at most 1920. */
        fun outputSize(cropW: Int, cropH: Int): Pair<Int, Int> {
            val codec = MediaCodec.createEncoderByType(MIME)
            try {
                val caps = codec.codecInfo.getCapabilitiesForType(MIME).videoCapabilities
                var scale = min(1.0, 1920.0 / max(cropW, cropH))
                repeat(30) {
                    val w = align16(cropW * scale)
                    val h = align16(cropH * scale)
                    if (caps.isSizeSupported(w, h)) return w to h
                    scale *= 0.9
                }
                return align16(cropW * scale) to align16(cropH * scale)
            } finally {
                codec.release()
            }
        }

        private fun align16(v: Double): Int = max(16, (v.toInt() / 16) * 16)
    }

    private val thread = HandlerThread("clip-recorder").apply { start() }
    private val handler = Handler(thread.looper)
    private val mainHandler = Handler(Looper.getMainLooper())

    /** The videos and the sound are written from two threads. */
    private val muxerLock = Any()
    private var audio: PlaybackAudioEncoder? = null

    @Volatile
    private var videoStartNanos = -1L

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglConfig: EGLConfig? = null

    private var program = 0
    private var texId = 0
    private var surfaceTexture: SurfaceTexture? = null
    private var captureSurface: Surface? = null
    private var virtualDisplay: VirtualDisplay? = null

    private val stMatrix = FloatArray(16)
    private var firstTimestamp = -1L
    private var stopping = false

    private val quad: FloatBuffer = floatBuffer(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
    private val texCoords: FloatBuffer = floatBuffer(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)

    fun start(onError: (Throwable) -> Unit) {
        handler.post {
            try {
                setup()
            } catch (t: Throwable) {
                Log.e(TAG, "setup", t)
                if (virtualDisplay == null) existingDisplay?.release()
                releaseAll()
                outputs.forEach { it.target.file.delete() }
                thread.quitSafely()
                mainHandler.post { onError(t) }
            }
        }
    }

    /** Stops recording; [onDone] receives the videos that came out valid, in the order of the targets. */
    fun stop(onDone: (List<File>) -> Unit) {
        handler.post {
            stopping = true
            try {
                virtualDisplay?.release()
                virtualDisplay = null
                audio?.stop()
                audio = null
            } catch (t: Throwable) {
                Log.e(TAG, "stop", t)
            }
            for (output in outputs) {
                try {
                    output.encoder?.let {
                        it.signalEndOfInputStream()
                        drain(output, true)
                    }
                    synchronized(muxerLock) {
                        if (output.muxerStarted) {
                            output.muxerStarted = false
                            output.muxer?.stop()
                            output.ok = output.frames > 0
                        }
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "stop output", t)
                }
            }
            releaseAll()
            outputs.filterNot { it.ok }.forEach { it.target.file.delete() }
            val files = outputs.filter { it.ok }.map { it.target.file }
            thread.quitSafely()
            mainHandler.post { onDone(files) }
        }
    }

    private fun setup() {
        check(outputs.isNotEmpty()) { "Nothing to record" }
        setupEgl()
        for (output in outputs) {
            val outW = output.target.outW
            val outH = output.target.outH
            val bitrate = (outW.toLong() * outH * 30 * 0.15).toInt().coerceIn(2_000_000, 12_000_000)
            val format = MediaFormat.createVideoFormat(MIME, outW, outH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val enc = MediaCodec.createEncoderByType(MIME)
            output.encoder = enc
            enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val encoderSurface = enc.createInputSurface()
            enc.start()
            output.muxer = MediaMuxer(output.target.file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            output.eglSurface =
                EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, encoderSurface, intArrayOf(EGL14.EGL_NONE), 0)
            check(output.eglSurface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface failed" }
        }
        makeCurrent(outputs.first())
        program = buildProgram()
        texId = createOesTexture()

        val st = SurfaceTexture(texId)
        st.setDefaultBufferSize(screenW, screenH)
        st.setOnFrameAvailableListener({ onFrame() }, handler)
        surfaceTexture = st
        captureSurface = Surface(st)

        // Only one capture per consent: when the selection already started it, point it here.
        virtualDisplay = existingDisplay?.also { it.surface = captureSurface } ?: projection.createVirtualDisplay(
            "OpenSticker",
            screenW,
            screenH,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            captureSurface,
            null,
            null
        )
        if (captureAudio) {
            audio = PlaybackAudioEncoder.start(projection, { videoStartNanos }) { buffer, info ->
                synchronized(muxerLock) {
                    for (output in outputs) {
                        if (output.muxerStarted && output.audioTrackIndex >= 0) {
                            // Every video gets the same sound: the buffer is read again from its start.
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            output.muxer?.writeSampleData(output.audioTrackIndex, buffer, info)
                        }
                    }
                }
            }
        }
    }

    private fun onFrame() {
        if (stopping) return
        val st = surfaceTexture ?: return
        try {
            st.updateTexImage()
            st.getTransformMatrix(stMatrix)
            val ts = st.timestamp
            if (firstTimestamp < 0) {
                firstTimestamp = ts
                videoStartNanos = System.nanoTime()
            }

            for (output in outputs) {
                draw(output, ts - firstTimestamp)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "frame", t)
        }
    }

    private fun makeCurrent(output: Output) {
        check(EGL14.eglMakeCurrent(eglDisplay, output.eglSurface, output.eglSurface, eglContext)) {
            "eglMakeCurrent failed"
        }
    }

    /** Draws the part of the screen of one target into its encoder. */
    private fun draw(output: Output, timeNanos: Long) {
        try {
            makeCurrent(output)
            val r = output.target.crop()
            GLES20.glViewport(0, 0, output.target.outW, output.target.outH)
            GLES20.glUseProgram(program)

            val aPos = GLES20.glGetAttribLocation(program, "aPos")
            val aTex = GLES20.glGetAttribLocation(program, "aTex")
            GLES20.glEnableVertexAttribArray(aPos)
            GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, quad)
            GLES20.glEnableVertexAttribArray(aTex)
            GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 0, texCoords)

            GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uSt"), 1, false, stMatrix, 0)
            // Texture coordinates have their origin at the bottom left.
            GLES20.glUniform4f(
                GLES20.glGetUniformLocation(program, "uCrop"),
                r.left.toFloat() / screenW,
                1f - r.bottom.toFloat() / screenH,
                r.width().toFloat() / screenW,
                r.height().toFloat() / screenH
            )
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "sTex"), 0)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            EGLExt.eglPresentationTimeANDROID(eglDisplay, output.eglSurface, timeNanos)
            EGL14.eglSwapBuffers(eglDisplay, output.eglSurface)
            output.frames++
            drain(output, false)
        } catch (t: Throwable) {
            Log.e(TAG, "draw", t)
        }
    }

    private fun drain(output: Output, endOfStream: Boolean) {
        val enc = output.encoder ?: return
        val mux = output.muxer ?: return
        val bufferInfo = output.bufferInfo
        var idle = 0
        while (true) {
            val index = enc.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream || ++idle > 200) return
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    synchronized(muxerLock) {
                        if (!output.muxerStarted) {
                            output.trackIndex = mux.addTrack(enc.outputFormat)
                            if (audio != null) {
                                output.audioTrackIndex = mux.addTrack(PlaybackAudioEncoder.trackFormat)
                            }
                            mux.start()
                            output.muxerStarted = true
                        }
                    }
                }
                index >= 0 -> {
                    val buffer: ByteBuffer = enc.getOutputBuffer(index) ?: run {
                        enc.releaseOutputBuffer(index, false)
                        return
                    }
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) bufferInfo.size = 0
                    synchronized(muxerLock) {
                        if (bufferInfo.size > 0 && output.muxerStarted) {
                            buffer.position(bufferInfo.offset)
                            buffer.limit(bufferInfo.offset + bufferInfo.size)
                            mux.writeSampleData(output.trackIndex, buffer, bufferInfo)
                        }
                    }
                    enc.releaseOutputBuffer(index, false)
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    private fun setupEgl() {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(eglDisplay != EGL14.EGL_NO_DISPLAY) { "EGL display not available" }
        val version = IntArray(2)
        check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "eglInitialize failed" }
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, 1, num, 0)
        check(num[0] > 0) { "No recordable EGL config" }
        eglConfig = configs[0]
        eglContext = EGL14.eglCreateContext(
            eglDisplay,
            configs[0],
            EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE),
            0
        )
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed" }
    }

    private fun buildProgram(): Int {
        fun compile(type: Int, src: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, src)
            GLES20.glCompileShader(shader)
            val status = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
            check(status[0] != 0) { "Shader: " + GLES20.glGetShaderInfoLog(shader) }
            return shader
        }
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, compile(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER))
        GLES20.glAttachShader(p, compile(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER))
        GLES20.glLinkProgram(p)
        val status = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] != 0) { "Program: " + GLES20.glGetProgramInfoLog(p) }
        return p
    }

    private fun createOesTexture(): Int {
        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex[0])
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return tex[0]
    }

    private fun releaseAll() {
        audio?.stop()
        audio = null
        try {
            virtualDisplay?.release()
        } catch (_: Throwable) {}
        virtualDisplay = null
        for (output in outputs) {
            try {
                if (output.muxerStarted) output.muxer?.stop()
            } catch (_: Throwable) {}
            output.muxerStarted = false
            try {
                output.muxer?.release()
            } catch (_: Throwable) {}
            output.muxer = null
            try {
                output.encoder?.stop()
            } catch (_: Throwable) {}
            try {
                output.encoder?.release()
            } catch (_: Throwable) {}
            output.encoder = null
        }
        captureSurface?.release()
        captureSurface = null
        surfaceTexture?.release()
        surfaceTexture = null
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            for (output in outputs) {
                if (output.eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, output.eglSurface)
                output.eglSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglReleaseThread()
            EGL14.eglTerminate(eglDisplay)
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
    }

    private fun floatBuffer(vararg values: Float): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(values)
            position(0)
        }
}
