package app.opal.core.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent

/**
 * Freezes whatever the managed app is playing while the pause screen is up.
 *
 * There is no public API to suspend another app's process, so this does two things:
 *  1. dispatch a media PAUSE key (best effort — honoured by most players),
 *  2. request audio focus, which every media app must respect.
 *
 * The focus is released 900ms after the pause screen goes away, so the player cannot resume
 * its audio the instant we close (B-01: “退出后视频仍在播放”) while still freeing the focus
 * within a second.
 */
object MediaPause {

    private const val TAG = "OpalMediaPause"
    private const val RELEASE_DELAY_MS = 900L

    private val handler = Handler(Looper.getMainLooper())
    private var focusRequest: AudioFocusRequest? = null
    private var holding = false
    private var pendingRelease: Runnable? = null

    fun pause(context: Context) {
        pendingRelease?.let { handler.removeCallbacks(it); pendingRelease = null }
        if (holding) return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            val args = android.view.KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE)
            am.dispatchMediaKeyEvent(args)
            am.dispatchMediaKeyEvent(android.view.KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
        }.onFailure { Log.d(TAG, "media key dispatch unavailable: ${it.message}") }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener { }
                    .build()
                am.requestAudioFocus(request)
                focusRequest = request
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            }
            holding = true
            Log.d(TAG, "audio focus taken — media paused")
        }.onFailure { Log.e(TAG, "could not take audio focus", it) }
    }

    /** Fire a pause key without touching focus — used when the user declines to enter. */
    fun stopPlayback(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            am.dispatchMediaKeyEvent(android.view.KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
            am.dispatchMediaKeyEvent(android.view.KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
            Log.d(TAG, "pause key sent")
        }.onFailure { Log.d(TAG, "pause key unavailable: ${it.message}") }
    }

    /**
     * Release after a grace period. When the user declined to enter the app we hold the focus a
     * lot longer, so the app that is now in the background cannot resume its audio.
     */
    fun resumeSoon(context: Context, delayMs: Long = RELEASE_DELAY_MS) {
        pendingRelease?.let { handler.removeCallbacks(it) }
        val app = context.applicationContext
        val runnable = Runnable { release(app) }
        pendingRelease = runnable
        handler.postDelayed(runnable, delayMs)
    }

    fun releaseNow(context: Context) {
        pendingRelease?.let { handler.removeCallbacks(it); pendingRelease = null }
        release(context.applicationContext)
    }

    private fun release(context: Context) {
        if (!holding) return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
            holding = false
            focusRequest = null
            Log.d(TAG, "audio focus released")
        }
    }
}
