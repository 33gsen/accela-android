package com.tachibanalabs.accela.service

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.SystemClock
import androidx.annotation.RawRes
import com.tachibanalabs.accela.R

/**
 * ACCELA's two sounds, from the desktop app: "Enter The Wired" when a download starts and "Let's All
 * Love Lain" when it ends, well or badly. A cancelled download makes no sound: the user is right there.
 */
enum class AccelaSound(@RawRes val res: Int, val lengthMs: Long) {
    ENTER(R.raw.etw, 2_210L),
    LEAVE(R.raw.lall, 2_370L),
}

/** When a sound may play (pure, JVM-tested). */
object SoundPolicy {
    /** What the system says about making noise right now. */
    data class Surroundings(
        /** ACCELA is on screen. Outside of it only the notification speaks. */
        val onScreen: Boolean,
        /** Not on silent nor vibrate. */
        val ringing: Boolean,
        val doNotDisturb: Boolean,
    )

    /**
     * [playingForMs] is what is left of the sound playing now (0 = none). An ending always speaks; a
     * start stays quiet under it, or two games in a row would talk over each other.
     */
    fun plays(sound: AccelaSound, enabled: Boolean, around: Surroundings, playingForMs: Long): Boolean =
        enabled && around.onScreen && around.ringing && !around.doNotDisturb &&
            (sound == AccelaSound.LEAVE || playingForMs <= 0L)

    /** The result notification brings its own sound unless ACCELA already made one. */
    fun notificationSound(enabled: Boolean, played: Boolean): Boolean = enabled && !played
}

/**
 * Plays [AccelaSound]s while ACCELA is on screen. The clips are only in memory between [onForeground]
 * and [onBackground], and going to the background cuts whatever is playing.
 */
class AccelaSounds(private val context: Context) {
    private var pool: SoundPool? = null
    private val clips = HashMap<AccelaSound, Int>()
    private val ready = HashSet<Int>()
    private var stream = 0
    private var endsAt = 0L
    private var onScreen = false

    fun onForeground() {
        onScreen = true
        if (pool != null) return
        runCatching {
            val created = SoundPool.Builder()
                .setMaxStreams(1)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .build()
            pool = created
            created.setOnLoadCompleteListener { from, id, status -> if (from === pool && status == 0) ready += id }
            AccelaSound.entries.forEach { clips[it] = created.load(context, it.res, 1) }
        }
    }

    fun onBackground() {
        onScreen = false
        stop()
        pool?.release()
        pool = null
        clips.clear()
        ready.clear()
    }

    /** True when the sound is really playing, so nobody else needs to make one. */
    fun play(sound: AccelaSound, enabled: Boolean): Boolean {
        val pool = pool ?: return false
        val clip = clips[sound]?.takeIf { it in ready } ?: return false
        if (!SoundPolicy.plays(sound, enabled, surroundings(), endsAt - SystemClock.elapsedRealtime())) return false
        stop()
        stream = runCatching { pool.play(clip, 1f, 1f, 1, 0, 1f) }.getOrDefault(0)
        if (stream != 0) endsAt = SystemClock.elapsedRealtime() + sound.lengthMs
        return stream != 0
    }

    fun stop() {
        if (stream != 0) runCatching { pool?.stop(stream) }
        stream = 0
        endsAt = 0L
    }

    private fun surroundings(): SoundPolicy.Surroundings {
        val audio = context.getSystemService(AudioManager::class.java)
        val filter = context.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter
        return SoundPolicy.Surroundings(
            onScreen = onScreen,
            ringing = audio?.ringerMode == AudioManager.RINGER_MODE_NORMAL,
            doNotDisturb = filter != null && filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
                filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN,
        )
    }
}
