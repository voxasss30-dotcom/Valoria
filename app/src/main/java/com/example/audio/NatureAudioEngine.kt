package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.render.PlayerController
import com.example.world.WorldConfig
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Lightweight procedural nature soundscape & calming BGM engine:
 * - Warm F-major acoustic pad + sparse harp/kalimba pentatonic plucks
 * - Organic multi-note songbird chirps across sunny meadows & woods
 * - Soft breathing meadow breeze
 * - Gentle grass-brush footsteps synchronized with PlayerController walk pace
 */
class NatureAudioEngine(
    private val playerController: PlayerController,
) {
    companion object {
        private const val SAMPLE_RATE = 22_050
        private const val CHUNK_SAMPLES = 1_024
        private const val TWO_PI = (2.0 * PI).toFloat()

        // F Major pentatonic frequencies (Hz): F4, G4, A4, C5, D5, F5, G5, A5
        private val HARP_SCALE_HZ = floatArrayOf(
            349.23f, 392.00f, 440.00f, 523.25f, 587.33f, 698.46f, 783.99f, 880.00f,
        )

        // Warm chord root + fifth + third in lower octave (Fmaj -> Dm -> Bb -> C)
        private val CHORD_FREQS = arrayOf(
            floatArrayOf(174.61f, 220.00f, 261.63f), // F3, A3, C4
            floatArrayOf(146.83f, 220.00f, 261.63f), // D3, A3, C4
            floatArrayOf(116.54f, 174.61f, 293.66f), // Bb2, F3, D4
            floatArrayOf(130.81f, 196.00f, 261.63f), // C3, G3, C4
        )
    }

    private class HarpVoice {
        var active = false
        var freq = 440f
        var phase = 0f
        var phase2 = 0f
        var amp = 0f
        var ageSec = 0f
    }

    private class BirdChirp {
        var active = false
        var fStart = 2200f
        var fEnd = 2800f
        var phase = 0f
        var trillPhase = 0f
        var trillRate = 28f
        var trillDepth = 90f
        var durationSec = 0.14f
        var ageSec = 0f
        var amp = 0.08f
    }

    private class FootstepVoice {
        var active = false
        var ageSec = 0f
        var durationSec = 0.13f
        var lpState = 0f
        var hpState = 0f
        var amp = 0f
        var isShallowWater = false
    }

    private val lock = Any()
    private var thread: Thread? = null

    @Volatile
    private var released = false

    @Volatile
    private var playing = false

    fun start() {
        synchronized(lock) {
            if (released) return
            playing = true
            if (thread == null) {
                thread = Thread(::audioLoop, "ValoriaAudio").apply {
                    isDaemon = true
                    priority = Thread.NORM_PRIORITY
                    start()
                }
            }
        }
    }

    fun pause() {
        playing = false
    }

    fun release() {
        synchronized(lock) {
            released = true
            playing = false
            thread?.interrupt()
            thread = null
        }
    }

    private fun audioLoop() {
        val minBufBytes = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(CHUNK_SAMPLES * 4)

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(minBufBytes * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (_: Throwable) {
            return
        }

        val pcm = ShortArray(CHUNK_SAMPLES)
        val dt = 1.0f / SAMPLE_RATE

        val harpVoices = Array(5) { HarpVoice() }
        var nextHarpVoice = 0
        var harpTimerSec = 0.8f

        val birdVoices = Array(2) { BirdChirp() }
        var nextBirdVoice = 0
        var birdPhraseNotesLeft = 0
        var birdNextNoteSec = 1.9f
        var birdPhraseBaseHz = 2350f

        val stepVoice = FootstepVoice()
        var prevWalkHalfCycle = -1

        val padPhases = FloatArray(3)
        var chordTimerSec = 0f
        var chordIndex = 0
        var masterGain = 0f
        var windLfoPhase = 0f
        var windLp = 0f
        var windLp2 = 0f
        var rng = 0x5A17_93E1L

        fun nextRand(): Float {
            rng = (rng * 6364136223846793005L + 1442695040888963407L)
            return ((rng ushr 40).toInt() and 0xFFFF) / 65535.0f
        }

        var trackStarted = false
        try {
            while (!released) {
                if (!playing) {
                    if (trackStarted) {
                        track.pause()
                        track.flush()
                        trackStarted = false
                        masterGain = 0f
                    }
                    try {
                        Thread.sleep(60L)
                    } catch (_: InterruptedException) {
                        if (released) break
                    }
                    continue
                }

                if (!trackStarted) {
                    track.play()
                    trackStarted = true
                }

                val speedNorm = playerController.moveSpeedNorm
                val altitudeM = (playerController.worldY - WorldConfig.PLAYER_EYE_HEIGHT_M).toFloat()
                val walkRad = playerController.walkCycleRad

                // Footstep trigger on walk cycle half-periods (left / right foot)
                val halfCycle = (walkRad / PI.toFloat()).toInt()
                if (speedNorm > 0.16f && halfCycle != prevWalkHalfCycle) {
                    prevWalkHalfCycle = halfCycle
                    stepVoice.active = true
                    stepVoice.ageSec = 0f
                    stepVoice.durationSec = 0.11f + nextRand() * 0.04f
                    stepVoice.amp = (0.042f + speedNorm * 0.036f).coerceAtMost(0.085f)
                    stepVoice.isShallowWater = altitudeM <= 0.35f
                }

                val targetChord = CHORD_FREQS[chordIndex]
                val breezeAltScale = 1.0f + (altitudeM.coerceIn(0f, 160f) / 160f) * 0.65f

                for (i in 0 until CHUNK_SAMPLES) {
                    // Smooth fade-in on start/resume
                    masterGain = (masterGain + 0.00025f).coerceAtMost(1.0f)

                    // 1. Slow ambient chord pad
                    chordTimerSec += dt
                    if (chordTimerSec >= 9.0f) {
                        chordTimerSec -= 9.0f
                        chordIndex = (chordIndex + 1) % CHORD_FREQS.size
                    }
                    var padSample = 0f
                    for (p in 0 until 3) {
                        padPhases[p] = (padPhases[p] + TWO_PI * targetChord[p] * dt) % TWO_PI
                        padSample += sin(padPhases[p].toDouble()).toFloat()
                    }
                    val chordEnv = sin((chordTimerSec / 9.0f) * PI).toFloat().coerceIn(0.25f, 1.0f)
                    padSample *= 0.017f * chordEnv

                    // 2. Gentle sparse pentatonic harp/kalimba plucks
                    harpTimerSec -= dt
                    if (harpTimerSec <= 0f) {
                        val v = harpVoices[nextHarpVoice]
                        nextHarpVoice = (nextHarpVoice + 1) % harpVoices.size
                        val noteIdx = (nextRand() * HARP_SCALE_HZ.size).toInt().coerceIn(0, HARP_SCALE_HZ.size - 1)
                        v.active = true
                        v.freq = HARP_SCALE_HZ[noteIdx]
                        v.phase = 0f
                        v.phase2 = 0f
                        v.ageSec = 0f
                        v.amp = 0.055f + nextRand() * 0.032f
                        // Occasional paired two-note chime, mostly restful spaces
                        harpTimerSec = if (nextRand() < 0.28f) 0.42f + nextRand() * 0.25f else 1.55f + nextRand() * 2.15f
                    }
                    var harpSum = 0f
                    for (v in harpVoices) {
                        if (!v.active) continue
                        v.ageSec += dt
                        if (v.ageSec > 2.6f) {
                            v.active = false
                            continue
                        }
                        v.phase = (v.phase + TWO_PI * v.freq * dt) % TWO_PI
                        v.phase2 = (v.phase2 + TWO_PI * v.freq * 2.0f * dt) % TWO_PI
                        val attack = (v.ageSec / 0.012f).coerceIn(0f, 1f)
                        val decay = exp(-v.ageSec * 1.95f)
                        val overtone = exp(-v.ageSec * 5.2f) * 0.26f
                        val tone = sin(v.phase.toDouble()).toFloat() + sin(v.phase2.toDouble()).toFloat() * overtone
                        harpSum += tone * v.amp * attack * decay
                    }

                    // 3. Peaceful forest songbird phrases
                    birdNextNoteSec -= dt
                    if (birdNextNoteSec <= 0f) {
                        if (birdPhraseNotesLeft <= 0) {
                            birdPhraseNotesLeft = 2 + (nextRand() * 3).toInt()
                            birdPhraseBaseHz = 1950f + nextRand() * 1150f
                        }
                        val bv = birdVoices[nextBirdVoice]
                        nextBirdVoice = (nextBirdVoice + 1) % birdVoices.size
                        val sweep = (nextRand() - 0.35f) * 650f
                        bv.active = true
                        bv.fStart = (birdPhraseBaseHz + (nextRand() - 0.5f) * 320f).coerceIn(1600f, 3600f)
                        bv.fEnd = (bv.fStart + sweep).coerceIn(1500f, 3900f)
                        bv.phase = 0f
                        bv.trillPhase = 0f
                        bv.trillRate = 24f + nextRand() * 22f
                        bv.trillDepth = if (nextRand() > 0.45f) 95f else 18f
                        bv.durationSec = 0.09f + nextRand() * 0.09f
                        bv.ageSec = 0f
                        bv.amp = 0.042f + nextRand() * 0.032f

                        birdPhraseNotesLeft--
                        birdNextNoteSec = if (birdPhraseNotesLeft > 0) {
                            0.11f + nextRand() * 0.14f
                        } else {
                            2.8f + nextRand() * 4.8f
                        }
                    }
                    var birdSum = 0f
                    for (bv in birdVoices) {
                        if (!bv.active) continue
                        bv.ageSec += dt
                        if (bv.ageSec >= bv.durationSec) {
                            bv.active = false
                            continue
                        }
                        val u = bv.ageSec / bv.durationSec
                        val env = sin(u * PI).toFloat()
                        bv.trillPhase = (bv.trillPhase + TWO_PI * bv.trillRate * dt) % TWO_PI
                        val instFreq = bv.fStart + (bv.fEnd - bv.fStart) * u +
                            sin(bv.trillPhase.toDouble()).toFloat() * bv.trillDepth
                        bv.phase = (bv.phase + TWO_PI * instFreq * dt) % TWO_PI
                        birdSum += sin(bv.phase.toDouble()).toFloat() * bv.amp * env * env
                    }

                    // 4. Soft meadow breeze (2-pole warm filtered noise + slow LFO swell)
                    windLfoPhase = (windLfoPhase + TWO_PI * 0.11f * dt) % TWO_PI
                    val white = (nextRand() - 0.5f) * 2.0f
                    windLp += (white - windLp) * 0.065f
                    windLp2 += (windLp - windLp2) * 0.045f
                    val breezeGain = (0.030f + (sin(windLfoPhase.toDouble()).toFloat() * 0.5f + 0.5f) * 0.028f) * breezeAltScale
                    val windSum = windLp2 * breezeGain

                    // 5. Soft grass-brush footsteps (or shallow shoreline swish)
                    var stepSum = 0f
                    if (stepVoice.active) {
                        stepVoice.ageSec += dt
                        if (stepVoice.ageSec >= stepVoice.durationSec) {
                            stepVoice.active = false
                        } else {
                            val u = stepVoice.ageSec / stepVoice.durationSec
                            val env = sin(u * PI).toFloat() * exp(-u * 2.2f)
                            val n = (nextRand() - 0.5f) * 2.0f
                            val lpAlpha = if (stepVoice.isShallowWater) 0.34f else 0.22f
                            stepVoice.lpState += (n - stepVoice.lpState) * lpAlpha
                            stepVoice.hpState += (stepVoice.lpState - stepVoice.hpState) * 0.05f
                            val rustle = stepVoice.lpState - stepVoice.hpState
                            stepSum = rustle * stepVoice.amp * env
                        }
                    }

                    val mixed = tanh((padSample + harpSum + birdSum + windSum + stepSum) * masterGain.toDouble()).toFloat()
                    pcm[i] = (mixed.coerceIn(-0.98f, 0.98f) * 32767f).toInt().toShort()
                }

                track.write(pcm, 0, CHUNK_SAMPLES)
            }
        } finally {
            try {
                if (trackStarted) track.stop()
            } catch (_: Throwable) {
            }
            track.release()
        }
    }
}
