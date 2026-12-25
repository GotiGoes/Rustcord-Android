package app.rustcord.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import android.util.Base64
import androidx.core.content.ContextCompat
import io.github.jaredmdobson.concentus.OpusApplication
import io.github.jaredmdobson.concentus.OpusEncoder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min
import kotlin.math.sqrt

data class RecordedVoiceMessage(
    val oggBytes: ByteArray,
    val durationSecs: Float,
    val waveformBase64: String
)

/**
 * Pure-Kotlin/Java Ogg Opus voice message recorder using Android AudioRecord
 * and Concentus OpusEncoder, muxed into an RFC 7845 Ogg Opus stream with a
 * Discord-compatible 64-sample RMS waveform.
 */
class OggOpusRecorder(private val context: Context) {
    companion object {
        private const val SAMPLE_RATE = 48_000
        private const val CHANNELS = 1
        private const val FRAME_SAMPLES = 960 // 20 ms
        private const val PRE_SKIP = 312
        private const val MAX_DURATION_MS = 120_000L

        private val OGG_CRC_TABLE = IntArray(256).apply {
            for (i in 0 until 256) {
                var r = i shl 24
                for (j in 0 until 8) {
                    r = if ((r and Int.MIN_VALUE) != 0) (r shl 1) xor 0x04C11DB7 else (r shl 1)
                }
                this[i] = r
            }
        }
    }

    private val recording = AtomicBoolean(false)
    private var workerThread: Thread? = null
    private var startTimeMs: Long = 0L

    @Volatile var currentLevel: Float = 0f
        private set

    private val opusPackets = ArrayList<ByteArray>()
    private val rmsSamples = ArrayList<Int>()
    private val lock = Any()

    fun isRecording(): Boolean = recording.get()

    fun elapsedMs(): Long = if (recording.get() && startTimeMs > 0L) {
        (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
    } else {
        0L
    }

    fun start(): Result<Unit> {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            return Result.failure(IllegalStateException("Microphone permission is required to record voice messages."))
        }
        if (recording.getAndSet(true)) return Result.success(Unit)
        synchronized(lock) {
            opusPackets.clear()
            rmsSamples.clear()
        }
        currentLevel = 0f
        startTimeMs = System.currentTimeMillis()
        workerThread = Thread(::captureLoop, "RustCord-VoiceMsgRec").apply {
            isDaemon = true
            start()
        }
        return Result.success(Unit)
    }

    fun cancel() {
        recording.set(false)
        val t = workerThread
        workerThread = null
        t?.interrupt()
        runCatching { t?.join(350L) }
        synchronized(lock) {
            opusPackets.clear()
            rmsSamples.clear()
        }
        currentLevel = 0f
    }

    fun stopAndFinalize(): Result<RecordedVoiceMessage> {
        recording.set(false)
        val t = workerThread
        workerThread = null
        t?.interrupt()
        runCatching { t?.join(500L) }
        currentLevel = 0f

        val packets: List<ByteArray>
        val rms: List<Int>
        synchronized(lock) {
            packets = opusPackets.toList()
            rms = rmsSamples.toList()
            opusPackets.clear()
            rmsSamples.clear()
        }

        if (packets.size < 10) {
            return Result.failure(IllegalStateException("Recording too short."))
        }

        val durationSecs = (packets.size * 0.02f).coerceAtLeast(0.2f)
        val oggBytes = muxOggOpus(packets)
        val waveformBytes = downsampleWaveform(rms, 64)
        val waveformB64 = Base64.encodeToString(waveformBytes, Base64.NO_WRAP)
        return Result.success(RecordedVoiceMessage(oggBytes, durationSecs, waveformB64))
    }

    private fun captureLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_SAMPLES * 4)

        var recorder: AudioRecord? = null
        try {
            recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recording.set(false)
                return
            }
            val encoder = OpusEncoder(SAMPLE_RATE, CHANNELS, OpusApplication.OPUS_APPLICATION_VOIP).apply {
                bitrate = 32_000
            }
            val pcm = ShortArray(FRAME_SAMPLES)
            val opusOut = ByteArray(1024)
            recorder.startRecording()

            while (recording.get() && !Thread.currentThread().isInterrupted) {
                if (System.currentTimeMillis() - startTimeMs >= MAX_DURATION_MS) {
                    break
                }
                val read = recorder.read(pcm, 0, FRAME_SAMPLES)
                if (read < 0) break
                if (read != FRAME_SAMPLES) continue

                var sumSq = 0.0
                for (i in 0 until FRAME_SAMPLES) {
                    val s = pcm[i].toDouble()
                    sumSq += s * s
                }
                val rmsVal = sqrt(sumSq / FRAME_SAMPLES)
                val norm = ((rmsVal / 6000.0).coerceIn(0.0, 1.0))
                currentLevel = norm.toFloat()

                val len = runCatching {
                    encoder.encode(pcm, 0, FRAME_SAMPLES, opusOut, 0, opusOut.size)
                }.getOrDefault(0)
                if (len > 0) {
                    val pkt = opusOut.copyOf(len)
                    synchronized(lock) {
                        opusPackets.add(pkt)
                        rmsSamples.add((norm * 255.0).toInt().coerceIn(0, 255))
                    }
                }
            }
        } catch (_: Throwable) {
            // Stopped or interrupted
        } finally {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
        }
    }

    private fun downsampleWaveform(samples: List<Int>, targetSize: Int): ByteArray {
        if (samples.isEmpty()) return ByteArray(targetSize) { 16 }
        val out = ByteArray(targetSize)
        val step = samples.size.toDouble() / targetSize.toDouble()
        for (i in 0 until targetSize) {
            val start = (i * step).toInt().coerceIn(0, samples.lastIndex)
            val end = ((i + 1) * step).toInt().coerceIn(start + 1, samples.size)
            var peak = 0
            for (j in start until end) {
                if (samples[j] > peak) peak = samples[j]
            }
            out[i] = peak.coerceIn(0, 255).toByte()
        }
        return out
    }

    private fun muxOggOpus(packets: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream(packets.size * 90 + 256)
        val serial = (System.currentTimeMillis() and 0x7FFFFFFFL).toInt()
        var seq = 0

        // Page 0: OpusHead (BOS)
        val head = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("OpusHead".toByteArray(Charsets.US_ASCII))
            put(1.toByte()) // version
            put(CHANNELS.toByte())
            putShort(PRE_SKIP.toShort())
            putInt(SAMPLE_RATE)
            putShort(0.toShort()) // output gain
            put(0.toByte()) // channel mapping family 0
        }.array()
        out.write(buildOggPage(0x02, 0L, serial, seq++, listOf(head)))

        // Page 1: OpusTags
        val vendor = "RustCord-Android".toByteArray(Charsets.US_ASCII)
        val tags = ByteBuffer.allocate(8 + 4 + vendor.size + 4).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("OpusTags".toByteArray(Charsets.US_ASCII))
            putInt(vendor.size)
            put(vendor)
            putInt(0) // 0 user comments
        }.array()
        out.write(buildOggPage(0x00, 0L, serial, seq++, listOf(tags)))

        // Audio pages: batch up to 25 packets (0.5s) per page
        var granule = PRE_SKIP.toLong()
        var idx = 0
        while (idx < packets.size) {
            val end = min(idx + 25, packets.size)
            val batch = packets.subList(idx, end)
            granule += batch.size.toLong() * FRAME_SAMPLES.toLong()
            val headerType = if (end == packets.size) 0x04 else 0x00 // EOS on last page
            out.write(buildOggPage(headerType, granule, serial, seq++, batch))
            idx = end
        }
        return out.toByteArray()
    }

    private fun buildOggPage(
        headerType: Int,
        granulePos: Long,
        serial: Int,
        pageSeq: Int,
        packets: List<ByteArray>
    ): ByteArray {
        val lacing = ArrayList<Byte>(packets.size * 2)
        var bodyLen = 0
        for (pkt in packets) {
            bodyLen += pkt.size
            var rem = pkt.size
            while (rem >= 255) {
                lacing.add(255.toByte())
                rem -= 255
            }
            lacing.add(rem.toByte())
        }

        val pageSize = 27 + lacing.size + bodyLen
        val page = ByteArray(pageSize)
        val bb = ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("OggS".toByteArray(Charsets.US_ASCII))
        bb.put(0.toByte()) // version
        bb.put(headerType.toByte())
        bb.putLong(granulePos)
        bb.putInt(serial)
        bb.putInt(pageSeq)
        bb.putInt(0) // CRC placeholder
        bb.put(lacing.size.toByte())
        for (b in lacing) bb.put(b)
        for (pkt in packets) bb.put(pkt)

        var crc = 0
        for (b in page) {
            crc = (crc shl 8) xor OGG_CRC_TABLE[((crc ushr 24) xor (b.toInt() and 0xFF)) and 0xFF]
        }
        bb.putInt(22, crc)
        return page
    }
}
