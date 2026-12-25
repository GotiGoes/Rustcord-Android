package app.rustcord.android

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.params.StreamConfigurationMap
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.core.content.ContextCompat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

enum class VideoQualityPreset(
    val label: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrateBps: Int
) {
    SD_480P("480p", 854, 480, 24, 900_000),
    HD_720P("720p", 1280, 720, 30, 1_800_000),
    FHD_1080P("1080p", 1920, 1080, 30, 3_000_000)
}

/**
 * Hardware-accelerated H.264 (AVC) video encoder engine for Android Screen Sharing
 * (via MediaProjection + VirtualDisplay) and Camera Streaming (via Camera2),
 * streaming Annex-B NAL units directly into Rust's DAVE + AEAD RFC 6184 RTP sender.
 */
class VideoStreamEngine(
    private val context: Context,
    private val onStats: ((Long) -> Unit)? = null,
    private val onStoppedExternally: (() -> Unit)? = null,
    private val onError: ((String) -> Unit)? = null
) {
    companion object {
        private const val TAG = "VideoStreamEngine"
        private const val MIME_AVC = "video/avc"
    }

    private val running = AtomicBoolean(false)
    private val framesSent = AtomicLong(0L)
    private val sessionGen = AtomicInteger(0)

    @Volatile private var currentMode: String = "NONE" // "NONE", "SCREEN", "CAMERA"
    @Volatile private var previewSurface: Surface? = null

    private var encoder: MediaCodec? = null
    private var encoderInputSurface: Surface? = null
    private var drainThread: Thread? = null

    private var mediaProjection: MediaProjection? = null
    private var mediaProjectionCallback: MediaProjection.Callback? = null
    private var virtualDisplay: VirtualDisplay? = null

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null

    fun isStreaming(): Boolean = running.get()
    fun mode(): String = currentMode

    fun setPreviewSurface(surface: Surface?) {
        val changed = previewSurface !== surface
        previewSurface = surface
        if (changed && currentMode == "CAMERA" && running.get()) {
            val cam = cameraDevice
            val encSurf = encoderInputSurface
            val handler = cameraHandler
            if (cam != null && encSurf != null && handler != null) {
                handler.post {
                    if (running.get() && cameraDevice === cam) {
                        configureCameraSession(cam, encSurf, handler)
                    }
                }
            }
        }
    }

    @Synchronized
    fun startScreenShare(
        resultCode: Int,
        resultData: Intent,
        quality: VideoQualityPreset
    ): Boolean {
        stop()
        return runCatching {
            val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                ?: error("MediaProjectionManager unavailable")
            val projection = mpm.getMediaProjection(resultCode, resultData)
                ?: error("Screen capture permission was not granted")

            // Android 14 (API 34+) REQUIRES registering a callback BEFORE createVirtualDisplay()
            val projCb = object : MediaProjection.Callback() {
                override fun onStop() {
                    if (currentMode == "SCREEN") {
                        stop()
                        onStoppedExternally?.invoke()
                    }
                }
            }
            projection.registerCallback(projCb, Handler(Looper.getMainLooper()))
            mediaProjection = projection
            mediaProjectionCallback = projCb

            val metrics = context.resources.displayMetrics
            val isPortrait = metrics.heightPixels >= metrics.widthPixels
            val encW = if (isPortrait) (quality.height and 0xFFFE) else (quality.width and 0xFFFE)
            val encH = if (isPortrait) (quality.width and 0xFFFE) else (quality.height and 0xFFFE)

            val surface = startH264Encoder(encW, encH, quality.fps, quality.bitrateBps)
            val vd = projection.createVirtualDisplay(
                "RustCord-ScreenShare",
                encW,
                encH,
                metrics.densityDpi.coerceAtLeast(160),
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                surface,
                null,
                null
            )
            virtualDisplay = vd
            currentMode = "SCREEN"
            true
        }.getOrElse { err ->
            Log.e(TAG, "Failed to start screen share", err)
            stop()
            onError?.invoke("Screen share failed: ${err.message ?: "unknown error"}")
            false
        }
    }

    private fun chooseSupportedCameraSize(
        map: StreamConfigurationMap?,
        targetW: Int,
        targetH: Int
    ): Size {
        val candidates = map?.getOutputSizes(MediaCodec::class.java)
            ?.filter { it.width >= 320 && it.height >= 240 && it.width <= 1920 && it.height <= 1080 }
            .orEmpty()
        if (candidates.isEmpty()) {
            return Size(640, 480)
        }
        val targetPixels = targetW.toLong() * targetH.toLong()
        return candidates.minByOrNull { sz ->
            val pixDiff = abs(sz.width.toLong() * sz.height.toLong() - targetPixels)
            val ratioPenalty = if (sz.width >= sz.height) 0L else 500_000L
            pixDiff + ratioPenalty
        } ?: Size(640, 480)
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    fun startCamera(
        useFrontCamera: Boolean,
        quality: VideoQualityPreset
    ): Boolean {
        stop()
        val hasCamPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCamPerm) {
            onError?.invoke("Camera permission is required to stream video.")
            return false
        }

        return runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: error("CameraManager unavailable")
            val desiredFacing = if (useFrontCamera) {
                CameraCharacteristics.LENS_FACING_FRONT
            } else {
                CameraCharacteristics.LENS_FACING_BACK
            }
            val camId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == desiredFacing
            } ?: cm.cameraIdList.firstOrNull() ?: error("No camera found on device")

            val chars = cm.getCameraCharacteristics(camId)
            val streamMap = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val chosen = chooseSupportedCameraSize(streamMap, quality.width, quality.height)
            val encW = chosen.width and 0xFFFE
            val encH = chosen.height and 0xFFFE
            Log.i(TAG, "Opening camera $camId at supported size ${encW}x${encH}")

            val encSurface = startH264Encoder(encW, encH, quality.fps, quality.bitrateBps)

            val ht = HandlerThread("RustCord-Camera2").apply { start() }
            cameraThread = ht
            val handler = Handler(ht.looper)
            cameraHandler = handler
            currentMode = "CAMERA"

            cm.openCamera(camId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (!running.get()) {
                        camera.close()
                        return
                    }
                    cameraDevice = camera
                    configureCameraSession(camera, encSurface, handler)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    if (cameraDevice === camera) cameraDevice = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    if (cameraDevice === camera) cameraDevice = null
                    onError?.invoke("Camera hardware error ($error).")
                }
            }, handler)
            true
        }.getOrElse { err ->
            Log.e(TAG, "Failed to start camera stream", err)
            stop()
            onError?.invoke("Camera failed: ${err.message ?: "unknown error"}")
            false
        }
    }

    private fun configureCameraSession(
        camera: CameraDevice,
        encSurface: Surface,
        handler: Handler,
        includePreview: Boolean = true
    ) {
        val gen = sessionGen.incrementAndGet()
        runCatching { captureSession?.close() }
        captureSession = null

        val targets = buildList {
            if (encSurface.isValid) add(encSurface)
            if (includePreview) {
                previewSurface?.takeIf { it.isValid }?.let { add(it) }
            }
        }
        if (targets.isEmpty() || !running.get() || cameraDevice !== camera) return

        runCatching {
            @Suppress("DEPRECATION")
            camera.createCaptureSession(
                targets,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (gen != sessionGen.get() || !running.get() || cameraDevice !== camera) {
                            runCatching { session.close() }
                            return
                        }
                        captureSession = session
                        runCatching {
                            val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                                targets.forEach { if (it.isValid) addTarget(it) }
                            }
                            session.setRepeatingRequest(req.build(), null, handler)
                        }.onFailure { e ->
                            // Ignore IllegalStateException when a newer session superseded this one
                            if (gen == sessionGen.get() && running.get() && e !is IllegalStateException) {
                                Log.e(TAG, "Camera repeating request failed", e)
                                onError?.invoke("Camera stream error: ${e.message}")
                            } else {
                                Log.d(TAG, "Ignoring superseded camera session state: ${e.message}")
                            }
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        if (gen != sessionGen.get() || !running.get() || cameraDevice !== camera) {
                            return
                        }
                        if (includePreview && targets.size > 1) {
                            Log.w(TAG, "Camera session with preview failed; retrying encoder-only")
                            configureCameraSession(camera, encSurface, handler, includePreview = false)
                        } else {
                            onError?.invoke("Could not configure camera capture session.")
                        }
                    }
                },
                handler
            )
        }.onFailure { e ->
            if (gen == sessionGen.get() && running.get() && e !is IllegalStateException) {
                Log.e(TAG, "createCaptureSession failed", e)
                onError?.invoke("Camera session failed: ${e.message}")
            }
        }
    }

    private fun startH264Encoder(width: Int, height: Int, fps: Int, bitrateBps: Int): Surface {
        val format = MediaFormat.createVideoFormat(MIME_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }
        val codec = MediaCodec.createEncoderByType(MIME_AVC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = codec.createInputSurface()
        codec.start()

        encoder = codec
        encoderInputSurface = surface
        framesSent.set(0L)
        running.set(true)

        drainThread = Thread({ drainEncoderLoop(codec) }, "RustCord-H264Enc").apply {
            isDaemon = true
            start()
        }
        return surface
    }

    private fun drainEncoderLoop(codec: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        var spsPps: ByteArray? = null
        var lastStatsAt = System.currentTimeMillis()

        try {
            while (running.get() && !Thread.currentThread().isInterrupted) {
                val outIdx = try {
                    codec.dequeueOutputBuffer(info, 25_000L)
                } catch (_: Throwable) {
                    break
                }
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val chunk = ByteArray(info.size)
                        outBuf.get(chunk)

                        val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val isKey = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                        if (isConfig) {
                            spsPps = chunk
                        } else {
                            val frameToSend = if (isKey && spsPps != null) {
                                ByteArray(spsPps!!.size + chunk.size).apply {
                                    System.arraycopy(spsPps!!, 0, this, 0, spsPps!!.size)
                                    System.arraycopy(chunk, 0, this, spsPps!!.size, chunk.size)
                                }
                            } else {
                                chunk
                            }
                            RustCordBridge.sendVideoH264(frameToSend)
                            val total = framesSent.incrementAndGet()
                            val now = System.currentTimeMillis()
                            if (now - lastStatsAt >= 1000L) {
                                lastStatsAt = now
                                onStats?.invoke(total)
                            }
                        }
                    }
                    runCatching { codec.releaseOutputBuffer(outIdx, false) }
                }
            }
        } catch (t: Throwable) {
            if (running.get() && t !is InterruptedException) {
                Log.e(TAG, "H264 encoder drain error", t)
                onError?.invoke("Video encoder stopped: ${t.message}")
            }
        }
    }

    @Synchronized
    fun stop() {
        running.set(false)
        currentMode = "NONE"
        sessionGen.incrementAndGet()

        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { cameraThread?.quitSafely() }
        cameraThread = null
        cameraHandler = null

        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        mediaProjectionCallback?.let { cb ->
            runCatching { mediaProjection?.unregisterCallback(cb) }
        }
        mediaProjectionCallback = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null

        val dt = drainThread
        drainThread = null
        dt?.interrupt()
        runCatching { dt?.join(800L) }

        runCatching { encoder?.stop() }
        runCatching { encoder?.release() }
        encoder = null
        runCatching { encoderInputSurface?.release() }
        encoderInputSurface = null
    }
}

/**
 * Hardware H.264 decoder loop that polls inbound Annex-B frames from Rust
 * and renders them directly onto a SurfaceView's GPU Surface with zero CPU copy.
 */
class RemoteVideoDecoder(
    private val outputSurface: Surface,
    private val width: Int = 1280,
    private val height: Int = 720,
    private val onFirstFrame: (() -> Unit)? = null
) {
    private val running = AtomicBoolean(false)
    private var worker: Thread? = null

    fun start() {
        if (running.getAndSet(true)) return
        worker = Thread(::runDecodeLoop, "RustCord-H264Dec").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running.set(false)
        val t = worker
        worker = null
        t?.interrupt()
        runCatching { t?.join(600L) }
    }

    private fun runDecodeLoop() {
        var decoder: MediaCodec? = null
        val info = MediaCodec.BufferInfo()
        var announced = false

        try {
            val format = MediaFormat.createVideoFormat("video/avc", width, height)
            decoder = MediaCodec.createDecoderByType("video/avc").apply {
                configure(format, outputSurface, null, 0)
                start()
            }

            while (running.get() && !Thread.currentThread().isInterrupted) {
                val packed = RustCordBridge.pollVideoFrames()
                if (packed.isEmpty()) {
                    Thread.sleep(16L)
                    continue
                }
                val bb = ByteBuffer.wrap(packed).order(ByteOrder.BIG_ENDIAN)
                while (bb.remaining() >= 8 && running.get()) {
                    bb.int // ssrc
                    val len = bb.int
                    if (len <= 0 || bb.remaining() < len) break
                    val frame = ByteArray(len)
                    bb.get(frame)

                    val inIdx = decoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        if (inBuf != null && inBuf.capacity() >= frame.size) {
                            inBuf.clear()
                            inBuf.put(frame)
                            decoder.queueInputBuffer(
                                inIdx,
                                0,
                                frame.size,
                                System.nanoTime() / 1000L,
                                0
                            )
                        }
                    }

                    var outIdx = decoder.dequeueOutputBuffer(info, 0L)
                    while (outIdx >= 0) {
                        decoder.releaseOutputBuffer(outIdx, true)
                        if (!announced) {
                            announced = true
                            onFirstFrame?.invoke()
                        }
                        outIdx = decoder.dequeueOutputBuffer(info, 0L)
                    }
                }
            }
        } catch (t: Throwable) {
            if (running.get() && t !is InterruptedException) {
                Log.w("RemoteVideoDecoder", "Decode loop ended", t)
            }
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
        }
    }
}
