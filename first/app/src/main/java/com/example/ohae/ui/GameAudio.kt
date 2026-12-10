package com.example.ohae.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.example.ohae.R
import com.example.ohae.data.ThemePreferences
import com.example.ohae.domain.GameSound

/** Short bundled sounds; media volume and the saved preference control playback. */
class GameAudio(context: Context) {
    private val preferences = ThemePreferences(context)
    private val loaded = mutableSetOf<Int>()
    private val streams = mutableListOf<Int>()
    private val pool = SoundPool.Builder().setMaxStreams(2).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    ).build()
    private val sounds: Map<GameSound, Int>
    private var released = false

    init {
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0 && !released) loaded += id }
        sounds = mapOf(
            GameSound.MOVE_X to R.raw.move_x, GameSound.MOVE_O to R.raw.move_o,
            GameSound.VICTORY to R.raw.victory, GameSound.DEFEAT to R.raw.defeat,
            GameSound.DRAW to R.raw.draw
        ).mapValues { (_, resource) -> pool.load(context, resource, 1) }
    }

    fun play(sound: GameSound) {
        if (released || !preferences.sounds) return
        val id = sounds.getValue(sound)
        // Never play a delayed, stale move after the next screen has opened.
        if (id in loaded) {
            stop()
            streams += pool.play(id, 0.55f, 0.55f, 1, 0, 1f)
        }
    }

    fun stop() { if (!released) { streams.forEach(pool::stop); streams.clear() } }
    fun release() {
        if (released) return
        stop()
        released = true
        pool.release()
        loaded.clear()
    }
}
