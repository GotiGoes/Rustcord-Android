package app.rustcord.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.Process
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
    SPEAKER, EARPIECE, BLUETOOTH
}

/**
 * Full-duplex 48 kHz Opus voice engine using Android AudioRecord/AudioTrack
 * and Concentus (pure-Java Opus codec), bridged to Rust's AEAD + DAVE RTP engine.
 */
class VoiceAudioEngine(private val context: Context) {
    companion object {
        private const val SAMPLE_RATE = 48_000
        private const val CHANNELS = 2
        private const val FRAME_SAMPLES_PER_CH = 960 // 20 ms at 48 kHz
        private const val STEREO_FRAME_SHORTS = FRAME_SAMPLES_PER_CH * CHANNELS
        private const val VAD_RMS_THRESHOLD = 220.0
        private const val VAD_HANGOVER_FRAMES = 15 // 300 ms
        private const val MAX_DECODERS = 32
    }

    private val running = AtomicBoolean(false)
    @Volatile private var muted: Boolean = false
    @Volatile private var deafened: Boolean = false
    @Volatile private var vadThreshold: Double = VAD_RMS_THRESHOLD
    @Volatile private var bitrateBps: Int = 64_000
    @Volatile private var outputRoute: AudioOutputRoute = AudioOutputRoute.SPEAKER
    @Volatile private var pushToTalkEnabled: Boolean = false
    @Volatile private var pttActive: Boolean = false

    private val ssrcToUser = ConcurrentHashMap<Int, String>()
    private val userVolumes = ConcurrentHashMap<String, Float>()
    private val locallyMutedUsers = ConcurrentHashMap<String, Boolean>()

    private var captureThread: Thread? = null
    private var playbackThread: Thread? = null
    private var audioManager: AudioManager? = null
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var previousSpeakerphoneOn: Boolean = false

    fun setMuteDeaf(selfMute: Boolean, selfDeaf: Boolean) {
        muted = selfMute
        deafened = selfDeaf
    }

    fun setAudioTuning(vadRmsThreshold: Float, bitrateKbps: Int) {
        vadThreshold = vadRmsThreshold.coerceIn(80f, 800f).toDouble()
        bitrateBps = bitrateKbps.coerceIn(32, 96) * 1000
    }

    fun setOutputRoute(route: AudioOutputRoute) {
        outputRoute = route
        if (running.get()) {
            applyOutputRoute(route)
        }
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

    @Suppress("DEPRECATION")
    private fun applyOutputRoute(route: AudioOutputRoute) {
        val am = audioManager ?: return
        runCatching {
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
                    AudioOutputRoute.EARPIECE -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                    } ?: devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                }
                if (target != null) {
                    am.setCommunicationDevice(target)
                }
            } else {
                when (route) {
                    AudioOutputRoute.BLUETOOTH -> {
                        am.isSpeakerphoneOn = false
                        am.startBluetoothSco()
                        am.isBluetoothScoOn = true
                    }
                    AudioOutputRoute.SPEAKER -> {
                        if (am.isBluetoothScoOn) {
                            am.stopBluetoothSco()
                            am.isBluetoothScoOn = false
                        }
                        am.isSpeakerphoneOn = true
                    }
                    AudioOutputRoute.EARPIECE -> {
                        if (am.isBluetoothScoOn) {
                            am.stopBluetoothSco()
                            am.isBluetoothScoOn = false
                        }
                        am.isSpeakerphoneOn = false
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    @Synchronized
    fun start(selfMute: Boolean, selfDeaf: Boolean) {
        muted = selfMute
        deafened = selfDeaf
        if (running.getAndSet(true)) return

        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audioManager = am
            if (am != null) {
                previousAudioMode = am.mode
                previousSpeakerphoneOn = am.isSpeakerphoneOn
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                applyOutputRoute(outputRoute)
            }
        }

        captureThread = Thread(::runCaptureLoop, "RustCord-VoiceCapture").apply {
            isDaemon = true
            start()
        }
        playbackThread = Thread(::runPlaybackLoop, "RustCord-VoicePlayback").apply {
            isDaemon = true
            start()
        }
    }

    @Suppress("DEPRECATION")
    @Synchronized
    fun stop() {
        if (!running.getAndSet(false)) return
        pttActive = false
        captureThread?.interrupt()
        playbackThread?.interrupt()
        captureThread = null
        playbackThread = null
        ssrcToUser.clear()
        runCatching {
            val am = audioManager
            if (am != null) {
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

    private fun runCaptureLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val hasMicPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMicPermission) return

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_SAMPLES_PER_CH * 4)

        var recorder: AudioRecord? = null
        try {
            recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                return
            }
            var appliedBitrate = bitrateBps
            val encoder = OpusEncoder(SAMPLE_RATE, CHANNELS, OpusApplication.OPUS_APPLICATION_VOIP).apply {
                bitrate = appliedBitrate
            }
            val monoBuf = ShortArray(FRAME_SAMPLES_PER_CH)
            val stereoBuf = ShortArray(STEREO_FRAME_SHORTS)
            val opusOut = ByteArray(1275)
            var hangover = 0

            recorder.startRecording()
            while (running.get() && !Thread.currentThread().isInterrupted) {
                val read = recorder.read(monoBuf, 0, FRAME_SAMPLES_PER_CH)
                if (read < 0) break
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
        } catch (_: Throwable) {
            // Audio capture stopped or interrupted
        } finally {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
        }
    }

    private fun runPlaybackLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(STEREO_FRAME_SHORTS * 4)

        var track: AudioTrack? = null
        try {
            track = AudioTrack.Builder()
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
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                return
            }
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
        } catch (_: Throwable) {
            // Audio playback stopped or interrupted
        } finally {
            runCatching { track?.stop() }
            runCatching { track?.release() }
        }
    }
}
