package com.example.ohae

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class SoundAssetsTest {
    @Test fun allBundledEffectsDecodeSuccessfullyInAndroidSoundPool() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pool = SoundPool.Builder().setMaxStreams(2).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build()).build()
        val done = CountDownLatch(5)
        val errors = AtomicInteger()
        pool.setOnLoadCompleteListener { _, _, status -> if (status != 0) errors.incrementAndGet(); done.countDown() }
        try {
            listOf(R.raw.move_x,R.raw.move_o,R.raw.victory,R.raw.defeat,R.raw.draw).forEach {
                assertTrue(pool.load(context,it,1) > 0)
            }
            assertTrue("Effects must finish decoding", done.await(10,TimeUnit.SECONDS))
            assertEquals(0, errors.get())
        } finally { pool.release() }
    }
}
