package io.github.sceneview.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import androidx.annotation.MainThread

/** A game's sound: during a call, Android 8 and later mute it even without audio focus. */
internal val spatialAudioAttributes: AudioAttributes by lazy {
    AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
}

/**
 * The audio focus of the [SpatialAudioNode]s that handle it: one request for every scene of the process, from
 * the first sound to the last, so that two nodes never take it from each other.
 */
internal object SpatialAudioFocus {

    /** Asked to play and not paused since: they play while the focus is held, and wait for it otherwise. */
    private val players = mutableSetOf<SpatialAudioPlayer>()
    private var session: Session? = null

    /** Returns `true` when [player] can start now. Otherwise it waits for the focus, unless Android refuses it. */
    @MainThread
    fun request(player: SpatialAudioPlayer): Boolean {
        players += player
        val current = session ?: Session(player.source.context).also {
            session = it
            it.open()
        }
        return current.held
    }

    /** A delayed grant keeps the request. A refusal drops it. */
    fun isWaiting(player: SpatialAudioPlayer) = player in players

    /** Forgets [player]. The last one gives the focus back. */
    @MainThread
    fun release(player: SpatialAudioPlayer) {
        if (players.remove(player) && players.isEmpty()) close()
    }

    private fun close() {
        players.clear()
        session?.close()
        session = null
    }

    /** From one request to its end. A new one each time: a late callback cannot reach the next request. */
    @Suppress("DEPRECATION") // The calls of Android 7.
    private class Session(private val appContext: Context) :
        BroadcastReceiver(), AudioManager.OnAudioFocusChangeListener {

        var held = false
            private set
        private val manager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        private val request = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(spatialAudioAttributes)
                // A sound started during a call plays when the call ends.
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(this)
                .build()
        } else {
            null
        }

        fun open() {
            appContext.registerReceiver(this, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
            val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager.requestAudioFocus(checkNotNull(request))
            } else {
                manager.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            }
            held = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            if (result == AudioManager.AUDIOFOCUS_REQUEST_FAILED) SpatialAudioFocus.close()
        }

        fun close() {
            appContext.unregisterReceiver(this)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager.abandonAudioFocusRequest(checkNotNull(request))
            } else {
                manager.abandonAudioFocus(this)
            }
        }

        override fun onAudioFocusChange(change: Int) {
            if (this !== session) return
            held = change == AudioManager.AUDIOFOCUS_GAIN
            players.toList().forEach {
                when (change) {
                    AudioManager.AUDIOFOCUS_GAIN -> it.play()
                    AudioManager.AUDIOFOCUS_LOSS -> it.pause()
                    // Also a navigation prompt on Android 7. Later versions lower the sound by themselves.
                    else -> it.interrupt()
                }
            }
        }

        /** Headphones unplugged. Nothing resumes by itself, not even the sounds a call interrupted. */
        override fun onReceive(context: Context, intent: Intent) {
            if (this === session) players.toList().forEach { it.pause() }
        }
    }
}
