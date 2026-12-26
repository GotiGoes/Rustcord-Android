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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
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
    private val onError: ((String) -> Unit)? = null,
    private val onVideoAspectRatio: ((Float) -> Unit)? = null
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
            val screenW = metrics.widthPixels.coerceAtLeast(320)
            val screenH = metrics.heightPixels.coerceAtLeast(320)
            val isPortrait = screenH >= screenW
            val maxW = if (isPortrait) quality.height else quality.width
            val maxH = if (isPortrait) quality.width else quality.height
            val scale = minOf(maxW.toFloat() / screenW, maxH.toFloat() / screenH, 1f)
            val encW = ((screenW * scale).toInt() and 0xFFFE).coerceAtLeast(16)
            val encH = ((screenH * scale).toInt() and 0xFFFE).coerceAtLeast(16)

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
            val sensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
            val streamMap = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val chosen = chooseSupportedCameraSize(streamMap, quality.width, quality.height)
            val encW = chosen.width and 0xFFFE
            val encH = chosen.height and 0xFFFE
            val metrics = context.resources.displayMetrics
            val displayIsPortrait = metrics.heightPixels >= metrics.widthPixels
            val swapForDisplay = displayIsPortrait && (sensorOrientation == 90 || sensorOrientation == 270)
            val previewAspect = if (swapForDisplay) {
                encH.toFloat() / encW.toFloat()
            } else {
                encW.toFloat() / encH.toFloat()
            }.coerceIn(0.4f, 3.0f)
            onVideoAspectRatio?.invoke(previewAspect)
            Log.i(TAG, "Opening camera $camId at supported size ${encW}x${encH} (sensor=${sensorOrientation}deg, previewAspect=$previewAspect)")

            val encSurface = startH264Encoder(encW, encH, quality.fps, quality.bitrateBps, sensorOrientation)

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
                    val wasCameraActive = running.get() && currentMode == "CAMERA"
                    camera.close()
                    if (cameraDevice === camera) cameraDevice = null
                    if (wasCameraActive) {
                        stop()
                        onError?.invoke("Camera was taken by another app.")
                        onStoppedExternally?.invoke()
                    }
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    val wasCameraActive = running.get() && currentMode == "CAMERA"
                    camera.close()
                    if (cameraDevice === camera) cameraDevice = null
                    onError?.invoke("Camera hardware error ($error).")
                    if (wasCameraActive) {
                        stop()
                        onStoppedExternally?.invoke()
                    }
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

    private fun startH264Encoder(
        width: Int,
        height: Int,
        fps: Int,
        bitrateBps: Int,
        rotationDegrees: Int = 0
    ): Surface {
        val format = MediaFormat.createVideoFormat(MIME_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            if (rotationDegrees != 0) {
                setInteger(MediaFormat.KEY_ROTATION, rotationDegrees)
            }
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
 * Central router that polls inbound H.264 frames from Rust once and fans them out
 * by SSRC to all active RemoteVideoDecoder instances (supporting 2x2 multi-peer grids
 * and PiP simultaneously without packet contention).
 */
object RemoteVideoHub {
    private const val TAG = "RemoteVideoHub"
    private const val SSRC_IDLE_MS = 2_500L

    private val decoders = CopyOnWriteArrayList<RemoteVideoDecoder>()
    private val activeSsrcLastSeen = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    private val running = AtomicBoolean(false)
    @Volatile private var poller: Thread? = null
    @Volatile var onActiveSsrcsChanged: ((List<Int>) -> Unit)? = null
    @Volatile private var lastReportedSsrcs: List<Int> = emptyList()

    fun register(decoder: RemoteVideoDecoder) {
        if (!decoders.contains(decoder)) {
            decoders.add(decoder)
        }
        ensureRunning()
    }

    fun unregister(decoder: RemoteVideoDecoder) {
        decoders.remove(decoder)
        if (decoders.isEmpty()) {
            stopPoller()
        }
    }

    fun activeSsrcsSnapshot(): List<Int> {
        val now = System.currentTimeMillis()
        return activeSsrcLastSeen.entries
            .filter { now - it.value <= SSRC_IDLE_MS }
            .map { it.key }
            .sorted()
    }

    private fun ensureRunning() {
        if (running.getAndSet(true)) return
        val next = Thread(::pollLoop, "RustCord-VideoHub").apply { isDaemon = true }
        poller = next
        next.start()
    }

    private fun stopPoller() {
        running.set(false)
        poller?.interrupt()
        poller = null
        activeSsrcLastSeen.clear()
        lastReportedSsrcs = emptyList()
    }

    private fun pollLoop() {
        // Only the current poller may run: a replaced one must not stop its successor.
        val self = Thread.currentThread()
        while (running.get() && poller === self && !self.isInterrupted) {
            try {
                val packed = RustCordBridge.pollVideoFrames()
                val now = System.currentTimeMillis()
                if (packed.isEmpty()) {
                    pruneIdleSsrcs(now)
                    Thread.sleep(14L)
                    continue
                }
                val bb = ByteBuffer.wrap(packed).order(ByteOrder.BIG_ENDIAN)
                while (bb.remaining() >= 8 && running.get()) {
                    val ssrc = bb.int
                    val len = bb.int
                    if (len <= 0 || bb.remaining() < len) break
                    val frame = ByteArray(len)
                    bb.get(frame)
                    activeSsrcLastSeen[ssrc] = now
                    dispatchFrame(ssrc, frame, now)
                }
                pruneIdleSsrcs(now)
            } catch (_: InterruptedException) {
                break
            } catch (t: Throwable) {
                Log.w(TAG, "Video hub poll error", t)
                runCatching { Thread.sleep(40L) }
            }
        }
        if (poller === self) running.set(false)
    }

    private fun pruneIdleSsrcs(now: Long) {
        activeSsrcLastSeen.entries.removeIf { now - it.value > SSRC_IDLE_MS }
        val snap = activeSsrcLastSeen.keys.sorted()
        if (snap != lastReportedSsrcs) {
            lastReportedSsrcs = snap
            onActiveSsrcsChanged?.invoke(snap)
        }
    }

    private fun dispatchFrame(ssrc: Int, frame: ByteArray, now: Long) {
        val list = decoders
        if (list.isEmpty()) return
        val claimedByExplicit = list.mapNotNull { it.targetSsrc }.toSet()
        for (dec in list) {
            val wanted = dec.targetSsrc
            if (wanted != null) {
                if (wanted == ssrc) dec.enqueueFrame(ssrc, frame)
            } else {
                val cur = dec.lockedSsrc
                if (cur == null) {
                    if (ssrc !in claimedByExplicit || list.size == 1) {
                        dec.enqueueFrame(ssrc, frame)
                    }
                } else if (cur == ssrc || now - dec.lastFrameAtMs > SSRC_IDLE_MS) {
                    dec.enqueueFrame(ssrc, frame)
                }
            }
        }
    }
}

/**
 * Hardware H.264 decoder for a single remote peer's video / screen-share stream.
 * Subscribes to RemoteVideoHub so multiple decoders can run concurrently in a 2x2 grid.
 */
class RemoteVideoDecoder(
    private val outputSurface: Surface,
    private val width: Int = 1280,
    private val height: Int = 720,
    @Volatile var targetSsrc: Int? = null,
    private val onFirstFrame: (() -> Unit)? = null,
    private val onError: ((String) -> Unit)? = null,
    private val onVideoSizeChanged: ((Int, Int) -> Unit)? = null
) {
    companion object {
        private const val MAX_RESTARTS = 4
        private const val MAX_QUEUE_FRAMES = 8
    }

    private val running = AtomicBoolean(false)
    private var worker: Thread? = null
    private val frameQueue = LinkedBlockingQueue<Pair<Int, ByteArray>>(MAX_QUEUE_FRAMES)

    @Volatile internal var lockedSsrc: Int? = null
    @Volatile internal var lastFrameAtMs: Long = 0L

    fun setPreferredSsrc(ssrc: Int?) {
        targetSsrc = ssrc
        frameQueue.clear()
    }

    internal fun enqueueFrame(ssrc: Int, frame: ByteArray) {
        if (!running.get()) return
        if (!frameQueue.offer(ssrc to frame)) {
            frameQueue.poll()
            frameQueue.offer(ssrc to frame)
        }
    }

    fun start() {
        if (running.getAndSet(true)) return
        RemoteVideoHub.register(this)
        worker = Thread(::runDecodeLoop, "RustCord-H264Dec").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running.set(false)
        RemoteVideoHub.unregister(this)
        frameQueue.clear()
        val t = worker
        worker = null
        t?.interrupt()
        runCatching { t?.join(600L) }
    }

    private fun runDecodeLoop() {
        val info = MediaCodec.BufferInfo()
        var announced = false
        var activeSsrc: Int? = null
        var consecutiveErrors = 0

        while (running.get() && !Thread.currentThread().isInterrupted && outputSurface.isValid) {
            var decoder: MediaCodec? = null
            try {
                val format = MediaFormat.createVideoFormat("video/avc", width, height)
                decoder = MediaCodec.createDecoderByType("video/avc").apply {
                    configure(format, outputSurface, null, 0)
                    runCatching { setVideoScalingMode(MediaCodec.VIDEO_SCALING_MODE_SCALE_TO_FIT) }
                    start()
                }

                while (running.get() && !Thread.currentThread().isInterrupted && outputSurface.isValid) {
                    val item = frameQueue.poll(30L, TimeUnit.MILLISECONDS) ?: continue
                    val (ssrc, frame) = item
                    if (activeSsrc != null && activeSsrc != ssrc) {
                        runCatching { decoder.flush() }
                    }
                    activeSsrc = ssrc
                    lockedSsrc = ssrc
                    lastFrameAtMs = System.currentTimeMillis()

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
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, 0)
                        }
                    }

                    var outIdx = decoder.dequeueOutputBuffer(info, 0L)
                    while (outIdx >= 0 || outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                            val outFmt = decoder.outputFormat
                            val cropW = if (outFmt.containsKey("crop-right") && outFmt.containsKey("crop-left")) {
                                outFmt.getInteger("crop-right") - outFmt.getInteger("crop-left") + 1
                            } else {
                                outFmt.getInteger(MediaFormat.KEY_WIDTH)
                            }
                            val cropH = if (outFmt.containsKey("crop-bottom") && outFmt.containsKey("crop-top")) {
                                outFmt.getInteger("crop-bottom") - outFmt.getInteger("crop-top") + 1
                            } else {
                                outFmt.getInteger(MediaFormat.KEY_HEIGHT)
                            }
                            val rot = if (outFmt.containsKey(MediaFormat.KEY_ROTATION)) {
                                outFmt.getInteger(MediaFormat.KEY_ROTATION)
                            } else 0
                            val effW = if (rot == 90 || rot == 270) cropH else cropW
                            val effH = if (rot == 90 || rot == 270) cropW else cropH
                            if (effW > 0 && effH > 0) {
                                onVideoSizeChanged?.invoke(effW, effH)
                            }
                        } else {
                            decoder.releaseOutputBuffer(outIdx, true)
                            consecutiveErrors = 0
                            if (!announced) {
                                announced = true
                                onFirstFrame?.invoke()
                            }
                        }
                        outIdx = decoder.dequeueOutputBuffer(info, 0L)
                    }
                }
            } catch (t: Throwable) {
                if (!running.get() || t is InterruptedException) break
                consecutiveErrors++
                Log.w("RemoteVideoDecoder", "Decode error ($consecutiveErrors/$MAX_RESTARTS)", t)
                if (consecutiveErrors >= MAX_RESTARTS) {
                    onError?.invoke("Remote video decoder stopped: ${t.message ?: "codec error"}")
                    break
                }
                runCatching { Thread.sleep(350L * consecutiveErrors) }
            } finally {
                runCatching { decoder?.stop() }
                runCatching { decoder?.release() }
            }
        }
    }
}
