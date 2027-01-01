package id.azavern.backupcenter

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.HandlerThread
import java.util.concurrent.atomic.AtomicLong

/** The view model selects a track on the main thread. One audio looper owns all player calls. */
internal class ThemePlayer(context: Context) {
    private val app = context.applicationContext
    private val manager by lazy { checkNotNull(app.getSystemService(AudioManager::class.java)) }
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private var handler: Handler? = null
    private var selection: ThemeTrack? = null
    @Volatile private var gain = musicGain(DEFAULT_MUSIC_VOLUME)
    private val generation = AtomicLong()

    // Audio looper only. Retain a small bookmark across interruptions and rotation.
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private var previous: ThemeTrack? = null
    private var position = 0
    private var ready = false

    fun select(track: ThemeTrack?, volume: Int, onError: () -> Unit) {
        val next = musicGain(volume)
        val changed = next != gain
        gain = next
        if (selection == track) {
            if (changed && track != null) {
                // Coalesce rapid slider events and leave the current track and focus intact.
                val id = generation.get()
                handler?.post {
                    if (id == generation.get() && ready && gain == next) {
                        try {
                            player?.setVolume(next, next)
                        } catch (_: IllegalStateException) {
                            release()
                            onError()
                        }
                    }
                }
            }
            return
        }
        selection = track
        val id = generation.incrementAndGet()
        val queue = handler ?: Handler(HandlerThread("ThemeMusic").apply { start() }.looper)
            .also { handler = it }
        queue.post {
            if (id != generation.get()) return@post
            release()
            if (track == null) return@post
            fun failed() {
                if (id != generation.get()) return
                release()
                onError()
            }
            try {
                if (previous != track) position = 0
                previous = track
                val audio = MediaPlayer()
                player = audio
                audio.setAudioAttributes(attributes)
                app.resources.openRawResourceFd(track.resource).use {
                    audio.setDataSource(it.fileDescriptor, it.startOffset, it.length)
                }
                audio.setOnErrorListener { _, _, _ ->
                    if (player === audio) failed()
                    true
                }
                audio.prepare()
                ready = true
                if (id != generation.get()) return@post
                audio.isLooping = true
                val initialGain = gain
                audio.setVolume(initialGain, initialGain)
                if (position > 0) audio.seekTo(position)
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attributes)
                    .setWillPauseWhenDucked(true)
                    .setOnAudioFocusChangeListener({ event ->
                        if (player === audio && id == generation.get()) {
                            try {
                                when (event) {
                                    AudioManager.AUDIOFOCUS_GAIN -> audio.start()
                                    AudioManager.AUDIOFOCUS_LOSS -> release()
                                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> audio.pause()
                                }
                            } catch (_: IllegalStateException) {
                                failed()
                            }
                        }
                    }, queue).build()
                if (manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                    focus = request
                    if (id == generation.get()) audio.start()
                } else failed()
            } catch (_: Exception) {
                failed()
            }
        }
    }

    private fun release() {
        val audio = player ?: return
        player = null
        if (ready) position = runCatching { audio.currentPosition }.getOrDefault(0)
        ready = false
        audio.release()
        focus?.let { manager.abandonAudioFocusRequest(it) }
        focus = null
    }

    fun close() {
        generation.incrementAndGet()
        handler?.let { queue ->
            queue.post { release() }
            queue.looper.quitSafely()
        }
        handler = null
    }
}
