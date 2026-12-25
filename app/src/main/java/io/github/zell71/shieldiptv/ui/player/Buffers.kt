package io.github.zell71.shieldiptv.ui.player

import android.app.ActivityManager
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl

/** A quarter of what Android lets the app use, so a 4K stream can't push everything else out on a small TV. */
fun bufferBytes(memoryClassMb: Int): Int = (memoryClassMb / 4).coerceIn(24, 96) * 1024 * 1024

private fun bufferBytes(context: Context): Int =
    bufferBytes(context.getSystemService(ActivityManager::class.java)?.memoryClass ?: 128)

/**
 * Live TV starts once a second of video is in, instead of the default two and a half, and keeps at most
 * 30 seconds ahead.
 */
@OptIn(UnstableApi::class)
internal fun liveBuffers(context: Context): DefaultLoadControl = DefaultLoadControl.Builder()
    .setBufferDurationsMs(10_000, 30_000, 1_000, 2_000)
    .setTargetBufferBytes(bufferBytes(context))
    .setPrioritizeTimeOverSizeThresholds(true)
    .build()

@OptIn(UnstableApi::class)
internal fun movieBuffers(context: Context): DefaultLoadControl = DefaultLoadControl.Builder()
    .setTargetBufferBytes(bufferBytes(context))
    .setPrioritizeTimeOverSizeThresholds(false)
    .build()

/** Tells Android this is a film or TV sound, so other apps go quiet for it and it goes quiet for them. */
internal val tvSound: AudioAttributes = AudioAttributes.Builder()
    .setUsage(C.USAGE_MEDIA)
    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
    .build()
