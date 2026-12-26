package app.rustcord.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.core.content.ContextCompat
import io.github.jaredmdobson.concentus.OpusApplication
import io.github.jaredmdobson.concentus.OpusDecoder
import io.github.jaredmdobson.concentus.OpusEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

enum class AudioOutputRoute {
    SPEAKER, EARPIECE, WIRED, BLUETOOTH
}

/**
 * Full-duplex 48 kHz Opus voice engine using Android AudioRecord/AudioTrack
 * and Concentus (pure-Java Opus codec), bridged to Rust's AEAD + DAVE RTP engine.
 */
class VoiceAudioEngine(
    private val context: Context,
    private val onError: ((String) -> Unit)? = null,
    private val onAvailableRoutesChanged: ((Set<AudioOutputRoute>, AudioOutputRoute) -> Unit)? = null
) {
    companion object {
        private const val TAG = "VoiceAudioEngine"
        private const val SAMPLE_RATE = 48_000
        private const val CHANNELS = 2
        private const val FRAME_SAMPLES_PER_CH = 960 // 20 ms at 48 kHz
        private const val STEREO_FRAME_SHORTS = FRAME_SAMPLES_PER_CH * CHANNELS
        private const val VAD_RMS_THRESHOLD = 220.0
        private const val VAD_HANGOVER_FRAMES = 15 // 300 ms
        private const val MAX_DECODERS = 32
    }

    private val running = AtomicBoolean(false)
    private val captureAlive = AtomicBoolean(false)
    private val playbackAlive = AtomicBoolean(false)
    @Volatile private var muted: Boolean = false
    @Volatile private var deafened: Boolean = false
    @Volatile private var vadThreshold: Double = VAD_RMS_THRESHOLD
    @Volatile private var bitrateBps: Int = 64_000
    @Volatile private var outputRoute: AudioOutputRoute = AudioOutputRoute.SPEAKER
    @Volatile private var pushToTalkEnabled: Boolean = false
    @Volatile private var pttActive: Boolean = false
    @Volatile private var noiseSuppressionEnabled: Boolean = true
    @Volatile private var echoCancellationEnabled: Boolean = true
    @Volatile private var autoGainControlEnabled: Boolean = true
    private var activeNoiseSuppressor: NoiseSuppressor? = null
    private var activeEchoCanceler: AcousticEchoCanceler? = null
    private var activeAutoGain: AutomaticGainControl? = null

    private val ssrcToUser = ConcurrentHashMap<Int, String>()
    private val userVolumes = ConcurrentHashMap<String, Float>()
    private val locallyMutedUsers = ConcurrentHashMap<String, Boolean>()

    private var captureThread: Thread? = null
    private var playbackThread: Thread? = null
    private var audioManager: AudioManager? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var previousSpeakerphoneOn: Boolean = false

    fun isRunning(): Boolean = running.get() && (captureAlive.get() || playbackAlive.get())
    fun isCaptureActive(): Boolean = captureAlive.get()

    fun setMuteDeaf(selfMute: Boolean, selfDeaf: Boolean) {
        muted = selfMute
        deafened = selfDeaf
    }

    fun setAudioEffects(noiseSuppression: Boolean, echoCancellation: Boolean, autoGainControl: Boolean) {
        noiseSuppressionEnabled = noiseSuppression
        echoCancellationEnabled = echoCancellation
        autoGainControlEnabled = autoGainControl
        runCatching { activeNoiseSuppressor?.enabled = noiseSuppression }
        runCatching { activeEchoCanceler?.enabled = echoCancellation }
        runCatching { activeAutoGain?.enabled = autoGainControl }
    }

    private fun attachAudioEffects(sessionId: Int) {
        releaseAudioEffects()
        runCatching {
            if (NoiseSuppressor.isAvailable()) {
                activeNoiseSuppressor = NoiseSuppressor.create(sessionId)?.apply {
                    enabled = noiseSuppressionEnabled
                }
            }
        }
        runCatching {
            if (AcousticEchoCanceler.isAvailable()) {
                activeEchoCanceler = AcousticEchoCanceler.create(sessionId)?.apply {
                    enabled = echoCancellationEnabled
                }
            }
        }
        runCatching {
            if (AutomaticGainControl.isAvailable()) {
                activeAutoGain = AutomaticGainControl.create(sessionId)?.apply {
                    enabled = autoGainControlEnabled
                }
            }
        }
    }

    private fun releaseAudioEffects() {
        runCatching { activeNoiseSuppressor?.release() }
        activeNoiseSuppressor = null
        runCatching { activeEchoCanceler?.release() }
        activeEchoCanceler = null
        runCatching { activeAutoGain?.release() }
        activeAutoGain = null
    }

    fun setAudioTuning(vadRmsThreshold: Float, bitrateKbps: Int) {
        vadThreshold = vadRmsThreshold.coerceIn(80f, 800f).toDouble()
        bitrateBps = bitrateKbps.coerceIn(32, 96) * 1000
    }

    /**
     * Switches audio output route. Returns true if the requested route was applied
     * (or queued while disconnected), or false if unavailable (e.g. no Bluetooth device
     * or missing BLUETOOTH_CONNECT permission on Android 12+).
     */
    fun setOutputRoute(route: AudioOutputRoute): Boolean {
        if (route == AudioOutputRoute.BLUETOOTH && !hasBluetoothConnectPermission()) {
            return false
        }
        if (running.get()) {
            val applied = applyOutputRoute(route)
            if (applied) {
                outputRoute = route
            }
            return applied
        }
        outputRoute = route
        return true
    }

    fun setPushToTalk(enabled: Boolean) {
        pushToTalkEnabled = enabled
        if (!enabled) {
            pttActive = false
        }
    }

    fun setPttActive(active: Boolean) {
        pttActive = active
    }

    fun registerSsrcUser(ssrc: Int, userId: String) {
        if (ssrc != 0 && userId.isNotBlank()) {
            ssrcToUser[ssrc] = userId
        }
    }

    fun setUserVolume(userId: String, gain: Float) {
        if (userId.isNotBlank()) {
            userVolumes[userId] = gain.coerceIn(0f, 2f)
        }
    }

    fun setUserLocalMute(userId: String, localMute: Boolean) {
        if (userId.isNotBlank()) {
            if (localMute) {
                locallyMutedUsers[userId] = true
            } else {
                locallyMutedUsers.remove(userId)
            }
        }
    }

    fun clearPerUserMixState() {
        ssrcToUser.clear()
    }

    private fun hasBluetoothConnectPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }

    @Suppress("DEPRECATION")
    private fun applyOutputRoute(route: AudioOutputRoute): Boolean {
        val am = audioManager ?: return false
        if (route == AudioOutputRoute.BLUETOOTH && !hasBluetoothConnectPermission()) {
            return false
        }
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = am.availableCommunicationDevices
                val target = when (route) {
                    AudioOutputRoute.BLUETOOTH -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    }
                    AudioOutputRoute.SPEAKER -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    AudioOutputRoute.WIRED -> devices.firstOrNull { isWiredDevice(it) }
                    AudioOutputRoute.EARPIECE -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    } ?: devices.firstOrNull { isWiredDevice(it) }
                }
                if (target != null) {
                    am.setCommunicationDevice(target)
                } else {
                    false
                }
            } else {
                when (route) {
                    AudioOutputRoute.BLUETOOTH -> {
                        if (!am.isBluetoothScoAvailableOffCall) {
                            return@runCatching false
                        }
                        am.isSpeakerphoneOn = false
                        am.startBluetoothSco()
                        am.isBluetoothScoOn = true
                        true
                    }
                    AudioOutputRoute.SPEAKER -> {
                        if (am.isBluetoothScoOn) {
                            am.stopBluetoothSco()
                            am.isBluetoothScoOn = false
                        }
                        am.isSpeakerphoneOn = true
                        true
                    }
                    AudioOutputRoute.WIRED, AudioOutputRoute.EARPIECE -> {
                        if (am.isBluetoothScoOn) {
                            am.stopBluetoothSco()
                            am.isBluetoothScoOn = false
                        }
                        am.isSpeakerphoneOn = false
                        true
                    }
                }
            }
        }.getOrElse { err ->
            Log.w(TAG, "Failed to apply audio route $route", err)
            false
        }
    }

    private fun isBluetoothDevice(dev: AudioDeviceInfo): Boolean {
        val t = dev.type
        if (t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && t == AudioDeviceInfo.TYPE_BLE_HEADSET) {
            return true
        }
        return false
    }

    private fun isWiredDevice(dev: AudioDeviceInfo): Boolean {
        val t = dev.type
        return t == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            t == AudioDeviceInfo.TYPE_USB_HEADSET ||
            t == AudioDeviceInfo.TYPE_USB_DEVICE
    }

    fun getAvailableOutputRoutes(): Set<AudioOutputRoute> {
        val routes = linkedSetOf(AudioOutputRoute.SPEAKER, AudioOutputRoute.EARPIECE)
        val am = audioManager ?: (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)
        if (am != null) {
            val devices = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am.availableCommunicationDevices
                } else {
                    am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
                }
            }.getOrDefault(emptyList())
            if (devices.any { isWiredDevice(it) }) routes.add(AudioOutputRoute.WIRED)
            if (devices.any { isBluetoothDevice(it) }) routes.add(AudioOutputRoute.BLUETOOTH)
        }
        return routes
    }

    private fun registerDeviceCallback(am: AudioManager) {
        if (audioDeviceCallback != null) return
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                if (!running.get()) return
                if (addedDevices.any { isWiredDevice(it) }) {
                    outputRoute = AudioOutputRoute.WIRED
                    applyOutputRoute(AudioOutputRoute.WIRED)
                } else if (outputRoute == AudioOutputRoute.BLUETOOTH && addedDevices.any { isBluetoothDevice(it) }) {
                    applyOutputRoute(AudioOutputRoute.BLUETOOTH)
                }
                onAvailableRoutesChanged?.invoke(getAvailableOutputRoutes(), outputRoute)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                if (!running.get()) return
                if (outputRoute == AudioOutputRoute.WIRED && removedDevices.any { isWiredDevice(it) }) {
                    if (!applyOutputRoute(AudioOutputRoute.WIRED)) {
                        outputRoute = AudioOutputRoute.SPEAKER
                        applyOutputRoute(AudioOutputRoute.SPEAKER)
                    }
                } else if (outputRoute == AudioOutputRoute.BLUETOOTH && removedDevices.any { isBluetoothDevice(it) }) {
                    if (!applyOutputRoute(AudioOutputRoute.BLUETOOTH)) {
                        outputRoute = AudioOutputRoute.SPEAKER
                        applyOutputRoute(AudioOutputRoute.SPEAKER)
                    }
                }
                onAvailableRoutesChanged?.invoke(getAvailableOutputRoutes(), outputRoute)
            }
        }
        runCatching {
            am.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
            audioDeviceCallback = cb
        }
    }

    @Suppress("DEPRECATION")
    @Synchronized
    fun start(selfMute: Boolean, selfDeaf: Boolean) {
        muted = selfMute
        deafened = selfDeaf
        val alreadyRunning = running.getAndSet(true)

        if (!alreadyRunning || audioManager == null) {
            runCatching {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                audioManager = am
                if (am != null) {
                    if (!alreadyRunning) {
                        previousAudioMode = am.mode
                        previousSpeakerphoneOn = am.isSpeakerphoneOn
                    }
                    am.mode = AudioManager.MODE_IN_COMMUNICATION
                    registerDeviceCallback(am)
                    if (!applyOutputRoute(outputRoute) &&
                        (outputRoute == AudioOutputRoute.BLUETOOTH || outputRoute == AudioOutputRoute.WIRED)
                    ) {
                        outputRoute = AudioOutputRoute.SPEAKER
                        applyOutputRoute(AudioOutputRoute.SPEAKER)
                    }
                    onAvailableRoutesChanged?.invoke(getAvailableOutputRoutes(), outputRoute)
                }
            }
        }

        if (captureThread?.isAlive != true) {
            captureThread = Thread(::runCaptureLoop, "RustCord-VoiceCapture").apply {
                isDaemon = true
                start()
            }
        }
        if (playbackThread?.isAlive != true) {
            playbackThread = Thread(::runPlaybackLoop, "RustCord-VoicePlayback").apply {
                isDaemon = true
                start()
            }
        }
    }

    @Suppress("DEPRECATION")
    @Synchronized
    fun stop() {
        val wasRunning = running.getAndSet(false)
        val cap = captureThread
        val play = playbackThread
        if (!wasRunning && cap == null && play == null && audioManager == null) return
        pttActive = false
        cap?.interrupt()
        play?.interrupt()
        runCatching { cap?.join(1200L) }
        runCatching { play?.join(1200L) }
        if (cap?.isAlive != true) captureThread = null
        if (play?.isAlive != true) playbackThread = null
        captureAlive.set(false)
        playbackAlive.set(false)
        ssrcToUser.clear()
        runCatching {
            val am = audioManager
            if (am != null) {
                audioDeviceCallback?.let { cb ->
                    runCatching { am.unregisterAudioDeviceCallback(cb) }
                    audioDeviceCallback = null
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am.clearCommunicationDevice()
                } else {
                    if (am.isBluetoothScoOn) {
                        am.stopBluetoothSco()
                        am.isBluetoothScoOn = false
                    }
                    am.isSpeakerphoneOn = previousSpeakerphoneOn
                }
                am.mode = previousAudioMode
            }
        }
        audioManager = null
    }

    private fun createAudioRecord(bufBytes: Int): AudioRecord? {
        repeat(2) { attempt ->
            val rec = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufBytes
                )
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            runCatching { rec?.release() }
            if (attempt == 0 && running.get()) {
                runCatching { Thread.sleep(150L) }
            }
        }
        return null
    }

    private fun createAudioTrack(bufBytes: Int): AudioTrack? {
        repeat(2) { attempt ->
            val tr = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull()
            if (tr != null && tr.state == AudioTrack.STATE_INITIALIZED) {
                return tr
            }
            runCatching { tr?.release() }
            if (attempt == 0 && running.get()) {
                runCatching { Thread.sleep(150L) }
            }
        }
        return null
    }

    private fun runCaptureLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        captureAlive.set(true)
        try {
            val hasMicPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMicPermission) {
                Log.w(TAG, "RECORD_AUDIO permission missing; mic capture skipped")
                onError?.invoke("Microphone permission is required to transmit voice.")
                return
            }

            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(FRAME_SAMPLES_PER_CH * 4)

            var recoveryAttempt = 0
            while (running.get() && !Thread.currentThread().isInterrupted) {
                var recorder: AudioRecord? = null
                var shouldRetry = false
                try {
                    recorder = createAudioRecord(minBuf * 2)
                    if (recorder == null) {
                        recoveryAttempt++
                        if (recoveryAttempt <= 3 && running.get()) {
                            Log.w(TAG, "AudioRecord init failed; retry $recoveryAttempt/3")
                            Thread.sleep(400L * recoveryAttempt)
                            continue
                        }
                        Log.e(TAG, "AudioRecord failed to initialize after retries")
                        onError?.invoke("Could not initialize microphone for voice capture.")
                        return
                    }
                    recoveryAttempt = 0

                    var appliedBitrate = bitrateBps
                    val encoder = OpusEncoder(SAMPLE_RATE, CHANNELS, OpusApplication.OPUS_APPLICATION_VOIP).apply {
                        bitrate = appliedBitrate
                    }
                    val monoBuf = ShortArray(FRAME_SAMPLES_PER_CH)
                    val stereoBuf = ShortArray(STEREO_FRAME_SHORTS)
                    val opusOut = ByteArray(1275)
                    var hangover = 0

                    attachAudioEffects(recorder.audioSessionId)
                    recorder.startRecording()
                    while (running.get() && !Thread.currentThread().isInterrupted) {
                        val read = recorder.read(monoBuf, 0, FRAME_SAMPLES_PER_CH)
                        if (read < 0) {
                            shouldRetry = running.get()
                            break
                        }
                        if (read != FRAME_SAMPLES_PER_CH) continue
                        if (muted) {
                            hangover = 0
                            continue
                        }

                        val targetBitrate = bitrateBps
                        if (targetBitrate != appliedBitrate) {
                            runCatching { encoder.bitrate = targetBitrate }
                            appliedBitrate = targetBitrate
                        }

                        if (pushToTalkEnabled) {
                            if (!pttActive) {
                                hangover = 0
                                continue
                            }
                        } else {
                            var sumSq = 0.0
                            for (i in 0 until FRAME_SAMPLES_PER_CH) {
                                val s = monoBuf[i].toDouble()
                                sumSq += s * s
                            }
                            val rms = sqrt(sumSq / FRAME_SAMPLES_PER_CH)
                            if (rms >= vadThreshold) {
                                hangover = VAD_HANGOVER_FRAMES
                            } else if (hangover > 0) {
                                hangover--
                            } else {
                                continue
                            }
                        }

                        // Upmix mono mic capture to 48 kHz stereo PCM expected by Discord Opus
                        for (i in 0 until FRAME_SAMPLES_PER_CH) {
                            val s = monoBuf[i]
                            stereoBuf[i * 2] = s
                            stereoBuf[i * 2 + 1] = s
                        }

                        val encodedLen = runCatching {
                            encoder.encode(stereoBuf, 0, FRAME_SAMPLES_PER_CH, opusOut, 0, opusOut.size)
                        }.getOrDefault(0)

                        if (encodedLen > 0) {
                            RustCordBridge.sendVoiceOpus(opusOut.copyOf(encodedLen))
                        }
                    }
                } catch (t: Throwable) {
                    if (t is InterruptedException || !running.get()) {
                        return
                    }
                    Log.e(TAG, "Voice capture loop error", t)
                    shouldRetry = true
                } finally {
                    runCatching { recorder?.stop() }
                    runCatching { recorder?.release() }
                }

                if (!shouldRetry || !running.get()) break
                recoveryAttempt++
                if (recoveryAttempt > 3) {
                    onError?.invoke("Voice capture stopped unexpectedly.")
                    break
                }
                runCatching { Thread.sleep(400L * recoveryAttempt) }
            }
        } finally {
            captureAlive.set(false)
            if (!playbackAlive.get()) {
                running.set(false)
        releaseAudioEffects()
            }
        }
    }

    private fun runPlaybackLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        playbackAlive.set(true)
        try {
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(STEREO_FRAME_SHORTS * 4)

            var recoveryAttempt = 0
            while (running.get() && !Thread.currentThread().isInterrupted) {
                var track: AudioTrack? = null
                var shouldRetry = false
                try {
                    track = createAudioTrack(minBuf * 2)
                    if (track == null) {
                        recoveryAttempt++
                        if (recoveryAttempt <= 3 && running.get()) {
                            Log.w(TAG, "AudioTrack init failed; retry $recoveryAttempt/3")
                            Thread.sleep(400L * recoveryAttempt)
                            continue
                        }
                        Log.e(TAG, "AudioTrack failed to initialize after retries")
                        onError?.invoke("Could not initialize audio playback for voice.")
                        return
                    }
                    recoveryAttempt = 0
                    track.play()

                    val decoders = LinkedHashMap<Int, OpusDecoder>()
                    val decodeBuf = ShortArray(STEREO_FRAME_SHORTS)
                    val mixBuf = IntArray(STEREO_FRAME_SHORTS)
                    val outBuf = ShortArray(STEREO_FRAME_SHORTS)

                    while (running.get() && !Thread.currentThread().isInterrupted) {
                        val packed = RustCordBridge.pollVoiceAudio()
                        if (packed.isEmpty() || deafened) {
                            Thread.sleep(15L)
                            continue
                        }

                        val bb = ByteBuffer.wrap(packed).order(ByteOrder.BIG_ENDIAN)
                        val framesBySsrc = LinkedHashMap<Int, MutableList<ByteArray>>()
                        while (bb.remaining() >= 6) {
                            val ssrc = bb.int
                            val len = bb.short.toInt() and 0xFFFF
                            if (len <= 0 || bb.remaining() < len) break
                            val opus = ByteArray(len)
                            bb.get(opus)
                            framesBySsrc.getOrPut(ssrc) { ArrayList(2) }.add(opus)
                        }

                        if (framesBySsrc.isEmpty()) {
                            Thread.sleep(10L)
                            continue
                        }

                        val maxBatch = framesBySsrc.values.maxOf { it.size }
                        for (step in 0 until maxBatch) {
                            mixBuf.fill(0)
                            var anyDecoded = false
                            var maxSamples = 0

                            for ((ssrc, list) in framesBySsrc) {
                                if (step >= list.size) continue
                                val uid = ssrcToUser[ssrc]
                                if (uid != null && locallyMutedUsers[uid] == true) continue
                                val gain = if (uid != null) (userVolumes[uid] ?: 1.0f) else 1.0f
                                if (gain <= 0.001f) continue

                                val opus = list[step]
                                val decoder = decoders.getOrPut(ssrc) {
                                    if (decoders.size >= MAX_DECODERS) {
                                        decoders.keys.firstOrNull()?.let { decoders.remove(it) }
                                    }
                                    OpusDecoder(SAMPLE_RATE, CHANNELS)
                                }
                                val decodedPerCh = runCatching {
                                    decoder.decode(opus, 0, opus.size, decodeBuf, 0, FRAME_SAMPLES_PER_CH, false)
                                }.getOrDefault(0)
                                if (decodedPerCh > 0) {
                                    val totalShorts = (decodedPerCh * CHANNELS).coerceAtMost(STEREO_FRAME_SHORTS)
                                    if (gain == 1.0f) {
                                        for (i in 0 until totalShorts) {
                                            mixBuf[i] += decodeBuf[i].toInt()
                                        }
                                    } else {
                                        for (i in 0 until totalShorts) {
                                            mixBuf[i] += (decodeBuf[i] * gain).toInt()
                                        }
                                    }
                                    if (totalShorts > maxSamples) maxSamples = totalShorts
                                    anyDecoded = true
                                }
                            }

                            if (anyDecoded && maxSamples > 0) {
                                for (i in 0 until maxSamples) {
                                    outBuf[i] = mixBuf[i].coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                                }
                                track.write(outBuf, 0, maxSamples)
                            }
                        }
                    }
                } catch (t: Throwable) {
                    if (t is InterruptedException || !running.get()) {
                        return
                    }
                    Log.e(TAG, "Voice playback loop error", t)
                    shouldRetry = true
                } finally {
                    runCatching { track?.stop() }
                    runCatching { track?.release() }
                }

                if (!shouldRetry || !running.get()) break
                recoveryAttempt++
                if (recoveryAttempt > 3) {
                    onError?.invoke("Voice playback stopped unexpectedly.")
                    break
                }
                runCatching { Thread.sleep(400L * recoveryAttempt) }
            }
        } finally {
            playbackAlive.set(false)
            if (!captureAlive.get()) {
                running.set(false)
            }
        }
    }
}
