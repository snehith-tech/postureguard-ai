package com.example.wellness.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

enum class AmbientSoundscape(
    val id: String,
    val label: String,
    val description: String
) {
    FOREST_BREEZE("forest", "Forest Breeze", "Soft rustling pine wind & gentle warmth"),
    OCEAN_WAVES("ocean", "Ocean Waves", "Slow rhythmic surf along a calm shore"),
    MOUNTAIN_RAIN("rain", "Mountain Rain", "Gentle steady rainfall over pine needles"),
    ZEN_CHIMES("chimes", "Zen Harmonics", "Warm harmonic resonance & soft stillness")
}

/**
 * Zero-dependency real-time procedural ambient sound synthesizer using Android AudioTrack.
 * Gracefully degrades to a silent no-op if audio hardware is unavailable (e.g. JVM tests).
 */
class AmbientSoundEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var playbackJob: Job? = null
    @Volatile
    private var currentVolume: Float = 0.55f
    @Volatile
    private var currentSoundscape: AmbientSoundscape = AmbientSoundscape.FOREST_BREEZE
    @Volatile
    private var isRunning: Boolean = false

    fun setVolume(volume: Float) {
        currentVolume = volume.coerceIn(0f, 1f)
    }

    fun start(soundscape: AmbientSoundscape, volume: Float = currentVolume) {
        currentSoundscape = soundscape
        currentVolume = volume.coerceIn(0f, 1f)
        if (isRunning) return
        isRunning = true

        playbackJob?.cancel()
        playbackJob = scope.launch {
            val sampleRate = 22050
            val minBufBytes = runCatching {
                AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
            }.getOrDefault(0)
            if (minBufBytes <= 0) {
                isRunning = false
                return@launch
            }

            val bufferSamples = (minBufBytes / 2).coerceAtLeast(2048)
            val audioTrack = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferSamples * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull()

            if (audioTrack == null) {
                isRunning = false
                return@launch
            }

            val pcm = ShortArray(bufferSamples)
            var sampleIndex = 0L
            // Pink noise / low-pass filter state
            var b0 = 0.0
            var b1 = 0.0
            var b2 = 0.0
            var lp = 0.0

            try {
                audioTrack.play()
                while (isActive && isRunning) {
                    val mode = currentSoundscape
                    val vol = currentVolume.toDouble()
                    for (i in pcm.indices) {
                        val t = sampleIndex.toDouble() / sampleRate.toDouble()
                        val white = Random.nextDouble(-1.0, 1.0)
                        b0 = 0.99765 * b0 + white * 0.0990460
                        b1 = 0.96300 * b1 + white * 0.2965164
                        b2 = 0.57000 * b2 + white * 1.0526913
                        val pink = (b0 + b1 + b2 + white * 0.1848) * 0.14

                        val sample = when (mode) {
                            AmbientSoundscape.FOREST_BREEZE -> {
                                lp = lp * 0.92 + pink * 0.08
                                val breeze = 0.55 + 0.45 * sin(2.0 * PI * 0.11 * t)
                                val warmTone = sin(2.0 * PI * 196.0 * t) * 0.03 * breeze
                                lp * 1.35 * breeze + warmTone
                            }
                            AmbientSoundscape.OCEAN_WAVES -> {
                                lp = lp * 0.88 + pink * 0.12
                                val swell = 0.35 + 0.65 * ((sin(2.0 * PI * 0.13 * t) + 1.0) * 0.5)
                                lp * 1.45 * swell
                            }
                            AmbientSoundscape.MOUNTAIN_RAIN -> {
                                lp = lp * 0.72 + (pink * 0.75 + white * 0.06) * 0.28
                                val shimmer = 0.85 + 0.15 * sin(2.0 * PI * 0.22 * t)
                                lp * 1.15 * shimmer
                            }
                            AmbientSoundscape.ZEN_CHIMES -> {
                                val env1 = 0.5 + 0.5 * sin(2.0 * PI * 0.08 * t)
                                val env2 = 0.5 + 0.5 * sin(2.0 * PI * 0.125 * t + 1.1)
                                val base = sin(2.0 * PI * 174.0 * t) * 0.16 * env1
                                val fifth = sin(2.0 * PI * 261.63 * t) * 0.10 * env2
                                val overtone = sin(2.0 * PI * 523.25 * t) * 0.04 * env1 * env2
                                lp = lp * 0.96 + pink * 0.04
                                base + fifth + overtone + lp * 0.35
                            }
                        }

                        val scaled = (sample * vol * 16000.0).coerceIn(-30000.0, 30000.0)
                        pcm[i] = scaled.toInt().toShort()
                        sampleIndex++
                    }
                    audioTrack.write(pcm, 0, pcm.size)
                }
            } catch (_: Throwable) {
                // Gracefully stop if audio focus or device audio is interrupted
            } finally {
                runCatching { audioTrack.stop() }
                runCatching { audioTrack.release() }
            }
        }
    }

    fun switchSoundscape(soundscape: AmbientSoundscape) {
        currentSoundscape = soundscape
    }

    fun stop() {
        isRunning = false
        playbackJob?.cancel()
        playbackJob = null
    }
}
