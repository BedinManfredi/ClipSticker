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
 * Captures the whole screen into a SurfaceTexture and draws into the H.264 encoder only the
 * rectangle returned by [cropProvider], read on every frame so the frame can be moved while recording.
 */
class ScreenCropRecorder(
    private val projection: MediaProjection,
    private val screenW: Int,
    private val screenH: Int,
    private val densityDpi: Int,
    private val outW: Int,
    private val outH: Int,
    private val outFile: File,
    /** Screen capture already running (started while choosing the area), or null to start one. */
    private val existingDisplay: VirtualDisplay?,
    /** Also record what the phone is playing (needs the record-audio permission). */
    private val captureAudio: Boolean,
    private val cropProvider: () -> Rect
) {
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

    private var encoder: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var trackIndex = -1
    private var muxerStarted = false

    /** The video and the sound are written from two threads. */
    private val muxerLock = Any()
    private var audio: PlaybackAudioEncoder? = null
    private var audioTrackIndex = -1

    @Volatile
    private var videoStartNanos = -1L
    private val bufferInfo = MediaCodec.BufferInfo()

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var program = 0
    private var texId = 0
    private var surfaceTexture: SurfaceTexture? = null
    private var captureSurface: Surface? = null
    private var virtualDisplay: VirtualDisplay? = null

    private val stMatrix = FloatArray(16)
    private var firstTimestamp = -1L
    private var frames = 0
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
                outFile.delete()
                thread.quitSafely()
                mainHandler.post { onError(t) }
            }
        }
    }

    /** Stops recording; [onDone] receives true when the MP4 is valid. */
    fun stop(onDone: (Boolean) -> Unit) {
        handler.post {
            stopping = true
            var ok = false
            try {
                virtualDisplay?.release()
                virtualDisplay = null
                audio?.stop()
                audio = null
                encoder?.let {
                    it.signalEndOfInputStream()
                    drain(true)
                }
                synchronized(muxerLock) {
                    if (muxerStarted) {
                        muxerStarted = false
                        muxer?.stop()
                        ok = frames > 0
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "stop", t)
            }
            releaseAll()
            if (!ok) outFile.delete()
            thread.quitSafely()
            mainHandler.post { onDone(ok) }
        }
    }

    private fun setup() {
        val bitrate = (outW.toLong() * outH * 30 * 0.15).toInt().coerceIn(2_000_000, 12_000_000)
        val format = MediaFormat.createVideoFormat(MIME, outW, outH).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val enc = MediaCodec.createEncoderByType(MIME)
        encoder = enc
        enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val encoderSurface = enc.createInputSurface()
        enc.start()
        muxer = MediaMuxer(outFile.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        setupEgl(encoderSurface)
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
                    if (muxerStarted && audioTrackIndex >= 0) muxer?.writeSampleData(audioTrackIndex, buffer, info)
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

            val r = cropProvider()
            GLES20.glViewport(0, 0, outW, outH)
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

            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ts - firstTimestamp)
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            frames++
            drain(false)
        } catch (t: Throwable) {
            Log.e(TAG, "frame", t)
        }
    }

    private fun drain(endOfStream: Boolean) {
        val enc = encoder ?: return
        val mux = muxer ?: return
        var idle = 0
        while (true) {
            val index = enc.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream || ++idle > 200) return
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    synchronized(muxerLock) {
                        if (!muxerStarted) {
                            trackIndex = mux.addTrack(enc.outputFormat)
                            if (audio != null) audioTrackIndex = mux.addTrack(PlaybackAudioEncoder.trackFormat)
                            mux.start()
                            muxerStarted = true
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
                        if (bufferInfo.size > 0 && muxerStarted) {
                            buffer.position(bufferInfo.offset)
                            buffer.limit(bufferInfo.offset + bufferInfo.size)
                            mux.writeSampleData(trackIndex, buffer, bufferInfo)
                        }
                    }
                    enc.releaseOutputBuffer(index, false)
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    private fun setupEgl(window: Surface) {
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
        eglContext = EGL14.eglCreateContext(
            eglDisplay,
            configs[0],
            EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE),
            0
        )
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], window, intArrayOf(EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) { "eglMakeCurrent failed" }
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
        try {
            if (muxerStarted) muxer?.stop()
        } catch (_: Throwable) {}
        muxerStarted = false
        try {
            muxer?.release()
        } catch (_: Throwable) {}
        muxer = null
        try {
            encoder?.stop()
        } catch (_: Throwable) {}
        try {
            encoder?.release()
        } catch (_: Throwable) {}
        encoder = null
        captureSurface?.release()
        captureSurface = null
        surfaceTexture?.release()
        surfaceTexture = null
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglReleaseThread()
            EGL14.eglTerminate(eglDisplay)
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        eglSurface = EGL14.EGL_NO_SURFACE
    }

    private fun floatBuffer(vararg values: Float): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(values)
            position(0)
        }
}
