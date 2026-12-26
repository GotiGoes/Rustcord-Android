package app.rustcord.android

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log

/**
 * Discord does not mix soundboard sounds into the voice stream: every client gets a
 * VOICE_CHANNEL_EFFECT_SEND event and plays the clip itself. Call from the main thread.
 */
object SoundboardPlayer {
    private const val MAX_ACTIVE = 4
    private val active = ArrayDeque<MediaPlayer>()

    fun play(soundId: String, volume: Float) {
        while (active.size >= MAX_ACTIVE) active.removeFirst().release()
        val player = MediaPlayer()
        active.addLast(player)
        fun done() {
            if (active.remove(player)) player.release()
        }
        runCatching {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    // Same route (speaker, headset, Bluetooth) as the call itself.
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            player.setVolume(volume, volume)
            player.setDataSource("https://cdn.discordapp.com/soundboard-sounds/$soundId")
            player.setOnPreparedListener { it.start() }
            player.setOnCompletionListener { done() }
            player.setOnErrorListener { _, what, extra ->
                Log.w("SoundboardPlayer", "Playback failed for $soundId ($what/$extra)")
                done()
                true
            }
            player.prepareAsync()
        }.onFailure {
            Log.w("SoundboardPlayer", "Could not play $soundId", it)
            done()
        }
    }

    fun stopAll() {
        while (active.isNotEmpty()) active.removeFirst().release()
    }
}
