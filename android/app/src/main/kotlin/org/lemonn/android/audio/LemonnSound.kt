// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.lemonn.android.R
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

enum class SoundCue {
    // Cinematic opening sequence (8 layered movie-style cues)
    INTRO_DROP,
    INTRO_BOUNCE,
    INTRO_GLINT,
    INTRO_SLICE,
    INTRO_SPLASH,
    INTRO_FLASH,
    INTRO_MORPH,
    INTRO_REVEAL,

    // Full-app tactile & alert sound effects (8 distinct cues)
    TAB_SWITCH,
    SLICE_TAP,
    BUTTON_TAP,
    TOGGLE_ON,
    TOGGLE_OFF,
    CLEAR_WHOOSH,
    SUCCESS,
    ERROR,
    UNAVAILABLE,
    NOTIFY,
    RENAME_SAVE,
}

/**
 * Movie-grade procedural DSP sound engine built on Android AudioTrack (44.1 kHz, 16-bit PCM).
 * Uses soft tanh mastering saturation so hits, slashes, splashes, and chimes sound loud,
 * full-bodied, and distortion-free. Uses USAGE_MEDIA for reliable audibility while still
 * honoring device Silent/Vibrate mode and the in-app Sound effects toggle.
 */
object LemonnSound {
    private const val SAMPLE_RATE = 44100
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cache = ConcurrentHashMap<SoundCue, ShortArray>()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    var enabled: Boolean = true

    @Volatile
    private var preloaded = false

    fun init(context: Context, initialEnabled: Boolean) {
        appContext = context.applicationContext
        enabled = initialEnabled
        LemonnHaptics.init(context, initialEnabled)
        if (!preloaded) {
            preloaded = true
            scope.launch {
                SoundCue.entries.forEach { cue ->
                    cache.putIfAbsent(cue, synthesize(cue))
                }
            }
        }
    }

    fun play(cue: SoundCue, haptic: HapticCue? = null) {
        if (haptic != null) {
            LemonnHaptics.play(haptic)
        }
        if (!enabled) return
        val ctx = appContext
        if (ctx != null) {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        }
        val isIntroSfx = cue.name.startsWith("INTRO_")
        scope.launch {
            val pcm = cache.getOrPut(cue) { synthesize(cue) }
            playPcm(pcm, volume = if (isIntroSfx) 0.42f else 0.78f)
        }
    }

    /** Plays the custom studio-mastered "Lemonn" sonic voice sting during the CGI opening animation. */
    fun playIntroNameSting() {
        if (!enabled) return
        val ctx = appContext ?: return
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        scope.launch(Dispatchers.Main) {
            runCatching {
                val mp = MediaPlayer.create(ctx, R.raw.lemonn_intro_name) ?: return@runCatching
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                mp.setVolume(0.55f, 0.55f)
                mp.setOnCompletionListener { it.release() }
                mp.setOnErrorListener { player, _, _ ->
                    player.release()
                    true
                }
                mp.start()
            }
        }
    }

    private fun playPcm(samples: ShortArray, volume: Float = 1.0f) {
        if (samples.isEmpty()) return
        val byteLen = samples.size * 2
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        runCatching {
            val track = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(byteLen)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.setVolume(volume.coerceIn(0f, 1f))
            track.write(samples, 0, samples.size)
            track.play()
            val durationMs = (samples.size * 1000L) / SAMPLE_RATE
            Thread.sleep(durationMs + 60L)
            track.stop()
            track.release()
        }
    }

    private fun synthesize(cue: SoundCue): ShortArray = when (cue) {
        SoundCue.INTRO_DROP -> genDropWhoosh()
        SoundCue.INTRO_BOUNCE -> genCinemaBounceBoom()
        SoundCue.INTRO_GLINT -> genBladeGlint()
        SoundCue.INTRO_SLICE -> genCinemaKatanaSlice()
        SoundCue.INTRO_SPLASH -> genJuicySplashBurst()
        SoundCue.INTRO_FLASH -> genRadianceBloom()
        SoundCue.INTRO_MORPH -> genHeroChordLock()
        SoundCue.INTRO_REVEAL -> genCardCascade()
        SoundCue.TAB_SWITCH -> genTabSwitch()
        SoundCue.SLICE_TAP -> genSlicePop()
        SoundCue.BUTTON_TAP -> genButtonTick()
        SoundCue.TOGGLE_ON -> genToggle(rising = true)
        SoundCue.TOGGLE_OFF -> genToggle(rising = false)
        SoundCue.CLEAR_WHOOSH -> genClearWhoosh()
        SoundCue.SUCCESS -> genSuccessFanfare()
        SoundCue.ERROR -> genErrorAlert()
        SoundCue.UNAVAILABLE -> genUnavailableAlert()
        SoundCue.NOTIFY -> genNotifyCrystal()
        SoundCue.RENAME_SAVE -> genRenameConfirm()
    }

    private fun samples(seconds: Double) = ShortArray((SAMPLE_RATE * seconds).toInt())

    // Soft analog-style saturation limiter for punchy, loud, clean movie audio
    private fun master(v: Double, drive: Double = 1.45, ceiling: Double = 0.94): Short {
        val sat = tanh(v * drive) / tanh(drive)
        return (sat.coerceIn(-1.0, 1.0) * ceiling * Short.MAX_VALUE).toInt().toShort()
    }

    // --- 8 Cinematic Opening Movie Effects ---

    private fun genDropWhoosh(): ShortArray {
        val out = samples(0.58)
        val rng = Random(11)
        var pTone = 0.0
        var pSub = 0.0
        var lp = 0.0
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            // Doppler whistle + air wind rush + rising sub tension
            val fTone = 1480.0 * exp(-2.3 * u) + 165.0
            val fSub = 75.0 + u * 55.0
            pTone += 2.0 * PI * fTone / SAMPLE_RATE
            pSub += 2.0 * PI * fSub / SAMPLE_RATE
            val noise = rng.nextDouble(-1.0, 1.0)
            lp += (0.04 + 0.24 * u) * (noise - lp)
            val env = sin(PI * u).let { it * it }
            val subEnv = u * u
            val s = sin(pTone) * 0.36 * env + lp * 0.85 * env + sin(pSub) * 0.32 * subEnv
            out[i] = master(s, drive = 1.4)
        }
        return out
    }

    private fun genCinemaBounceBoom(): ShortArray {
        val out = samples(0.42)
        val rng = Random(23)
        var phase = 0.0
        var subPhase = 0.0
        for (i in out.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            val u = i.toDouble() / out.size
            // Massive trailer sub-drop impact + elastic squash rebound
            val fSub = 135.0 * exp(-5.2 * t) + 42.0
            val fBody = if (u < 0.30) 240.0 - u * 380.0 else 118.0 + (u - 0.30) * 190.0
            subPhase += 2.0 * PI * fSub / SAMPLE_RATE
            phase += 2.0 * PI * fBody / SAMPLE_RATE
            val att = (t / 0.004).coerceAtMost(1.0)
            val subEnv = exp(-7.2 * t)
            val bodyEnv = exp(-12.0 * t)
            val punchNoise = if (t < 0.04) rng.nextDouble(-1.0, 1.0) * exp(-65.0 * t) * 0.55 else 0.0
            val s = sin(subPhase) * 0.85 * subEnv + sin(phase) * 0.55 * bodyEnv + sin(phase * 2.0) * 0.18 * bodyEnv + punchNoise
            out[i] = master(s * att, drive = 1.75)
        }
        return out
    }

    private fun genBladeGlint(): ShortArray {
        val out = samples(0.16)
        var p = 0.0
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val f = 1400.0 + u * 2400.0
            p += 2.0 * PI * f / SAMPLE_RATE
            val env = sin(PI * u)
            out[i] = master((sin(p) * 0.45 + sin(p * 1.5) * 0.25) * env, drive = 1.2)
        }
        return out
    }

    private fun genCinemaKatanaSlice(): ShortArray {
        val out = samples(0.42)
        val rng = Random(42)
        var p1 = 0.0
        var p2 = 0.0
        var p3 = 0.0
        var pSub = 0.0
        var prev = 0.0
        for (i in out.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            val u = i.toDouble() / out.size
            // Sharp metallic air whip
            val raw = rng.nextDouble(-1.0, 1.0)
            val hp = raw - prev * 0.88
            prev = raw
            // Triple layered steel ring harmonics
            val f1 = 3600.0 * exp(-2.9 * u) + 920.0
            val f2 = 5400.0 * exp(-2.4 * u) + 1380.0
            val f3 = 2150.0 * exp(-1.6 * u) + 640.0
            val fSub = 180.0 * exp(-8.0 * t) + 62.0
            p1 += 2.0 * PI * f1 / SAMPLE_RATE
            p2 += 2.0 * PI * f2 / SAMPLE_RATE
            p3 += 2.0 * PI * f3 / SAMPLE_RATE
            pSub += 2.0 * PI * fSub / SAMPLE_RATE
            val att = (t / 0.005).coerceAtMost(1.0)
            val env = exp(-7.2 * t)
            val subEnv = exp(-14.0 * t)
            val s = hp * 0.72 * env +
                (sin(p1) * 0.42 + sin(p2) * 0.28 + sin(p3) * 0.34) * env +
                sin(pSub) * 0.48 * subEnv
            out[i] = master(s * att, drive = 1.65)
        }
        return out
    }

    private fun genJuicySplashBurst(): ShortArray {
        val out = samples(0.56)
        val rng = Random(77)
        var prev = 0.0
        val popStarts = doubleArrayOf(0.015, 0.075, 0.135, 0.20, 0.265, 0.34, 0.41)
        val popFreqs = doubleArrayOf(540.0, 720.0, 910.0, 1140.0, 860.0, 1320.0, 1540.0)
        for (i in out.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            val u = i.toDouble() / out.size
            // Wide sparkling citrus mist fizz
            val raw = rng.nextDouble(-1.0, 1.0)
            val fizz = (raw - prev * 0.62) * 0.58
            prev = raw
            val fizzEnv = (t / 0.012).coerceAtMost(1.0) * exp(-4.8 * t)

            // 7 glossy rising droplet plops
            var drops = 0.0
            for (k in popStarts.indices) {
                val dt = t - popStarts[k]
                if (dt >= 0.0 && dt < 0.11) {
                    val f = popFreqs[k] * (1.0 + dt * 6.0)
                    drops += sin(2.0 * PI * f * dt) * (dt / 0.003).coerceAtMost(1.0) * exp(-34.0 * dt) * 0.48
                }
            }
            val tail = if (u > 0.88) (1.0 - u) / 0.12 else 1.0
            out[i] = master((fizz * fizzEnv + drops) * tail, drive = 1.5)
        }
        return out
    }

    private fun genRadianceBloom(): ShortArray {
        val out = samples(0.52)
        val notes = doubleArrayOf(392.00, 587.33, 783.99, 1174.66)
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val t = i.toDouble() / SAMPLE_RATE
            val swell = sin(PI * u).let { it * it }
            var sum = 0.0
            notes.forEachIndexed { idx, f ->
                sum += sin(2.0 * PI * f * t + idx * 0.4) * (0.28 / (idx * 0.25 + 1.0))
            }
            out[i] = master(sum * swell * 1.15, drive = 1.3)
        }
        return out
    }

    private fun genHeroChordLock(): ShortArray {
        val out = samples(1.15)
        // Grand cinema harmonic lock-in (C4 bass + G4 + C5 + E5 + G5 + B5 + D6 shimmer)
        val notes = doubleArrayOf(261.63, 392.00, 523.25, 659.25, 783.99, 987.77, 1174.66)
        val starts = doubleArrayOf(0.0, 0.02, 0.055, 0.095, 0.135, 0.175, 0.22)
        val weights = doubleArrayOf(0.48, 0.36, 0.40, 0.34, 0.34, 0.26, 0.24)
        for (i in out.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            val u = i.toDouble() / out.size
            var sum = 0.0
            for (k in notes.indices) {
                val dt = t - starts[k]
                if (dt >= 0.0) {
                    val f = notes[k]
                    val att = (dt / 0.012).coerceAtMost(1.0)
                    val dec = exp(-3.4 * dt)
                    val shimmer = sin(2.0 * PI * f * dt) * 0.78 +
                        sin(2.0 * PI * f * 2.0 * dt) * 0.16 +
                        sin(2.0 * PI * f * 3.0 * dt) * 0.06
                    sum += shimmer * weights[k] * att * dec
                }
            }
            val tail = if (u > 0.88) (1.0 - u) / 0.12 else 1.0
            out[i] = master(sum * 0.62 * tail, drive = 1.45)
        }
        return out
    }

    private fun genCardCascade(): ShortArray {
        val out = samples(0.28)
        val notes = doubleArrayOf(659.25, 783.99, 1046.50)
        val starts = doubleArrayOf(0.0, 0.055, 0.11)
        for (i in out.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            var sum = 0.0
            for (k in notes.indices) {
                val dt = t - starts[k]
                if (dt >= 0.0) {
                    sum += sin(2.0 * PI * notes[k] * dt) * (dt / 0.004).coerceAtMost(1.0) * exp(-16.0 * dt) * 0.38
                }
            }
            out[i] = master(sum, drive = 1.25)
        }
        return out
    }

    // --- Full-App Tactile & Alert Effects ---

    private fun genTabSwitch(): ShortArray {
        val out = samples(0.065)
        var phase = 0.0
        for (i in out.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            val u = i.toDouble() / out.size
            val f = 540.0 + u * 240.0
            phase += 2.0 * PI * f / SAMPLE_RATE
            val env = (t / 0.003).coerceAtMost(1.0) * exp(-38.0 * t)
            out[i] = master(sin(phase) * env * 0.68, drive = 1.3)
        }
        return out
    }

    private fun genSlicePop(): ShortArray {
        val out = samples(0.09)
        var phase = 0.0
        for (i in out.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            val u = i.toDouble() / out.size
            val f = 640.0 + u * 480.0
            phase += 2.0 * PI * f / SAMPLE_RATE
            val env = (t / 0.003).coerceAtMost(1.0) * exp(-28.0 * t)
            out[i] = master((sin(phase) * 0.78 + sin(phase * 1.5) * 0.24) * env * 0.75, drive = 1.35)
        }
        return out
    }

    private fun genButtonTick(): ShortArray {
        val out = samples(0.045)
        for (i in out.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = (t / 0.002).coerceAtMost(1.0) * exp(-64.0 * t)
            out[i] = master(sin(2.0 * PI * 480.0 * t) * env * 0.56, drive = 1.25)
        }
        return out
    }

    private fun genToggle(rising: Boolean): ShortArray {
        val out = samples(0.11)
        val n1 = if (rising) 523.25 else 659.25
        val n2 = if (rising) 783.99 else 440.00
        for (i in out.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            var sum = 0.0
            if (t < 0.06) {
                sum += sin(2.0 * PI * n1 * t) * (t / 0.003).coerceAtMost(1.0) * exp(-28.0 * t) * 0.55
            }
            val dt = t - 0.042
            if (dt >= 0.0) {
                sum += sin(2.0 * PI * n2 * dt) * (dt / 0.003).coerceAtMost(1.0) * exp(-26.0 * dt) * 0.62
            }
            out[i] = master(sum, drive = 1.3)
        }
        return out
    }

    private fun genClearWhoosh(): ShortArray {
        val out = samples(0.22)
        val rng = Random(91)
        var lp = 0.0
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val raw = rng.nextDouble(-1.0, 1.0)
            lp += (0.28 * (1.0 - u) + 0.05) * (raw - lp)
            val env = sin(PI * u)
            out[i] = master(lp * env * 1.1, drive = 1.4)
        }
        return out
    }

    private fun genSuccessFanfare(): ShortArray {
        val out = samples(0.72)
        // Bright victorious 4-note movie chime + glowing sustain chord
        val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.50, 1318.51)
        val starts = doubleArrayOf(0.0, 0.075, 0.15, 0.225, 0.225)
        val weights = doubleArrayOf(0.45, 0.48, 0.52, 0.55, 0.25)
        for (i in out.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            val u = i.toDouble() / out.size
            var sum = 0.0
            for (k in notes.indices) {
                val dt = t - starts[k]
                if (dt >= 0.0) {
                    val f = notes[k]
                    val att = (dt / 0.006).coerceAtMost(1.0)
                    val dec = exp(-5.8 * dt)
                    sum += (sin(2.0 * PI * f * dt) * 0.78 + sin(2.0 * PI * f * 2.0 * dt) * 0.18) * weights[k] * att * dec
                }
            }
            val tail = if (u > 0.88) (1.0 - u) / 0.12 else 1.0
            out[i] = master(sum * 0.68 * tail, drive = 1.45)
        }
        return out
    }

    private fun genErrorAlert(): ShortArray {
        val out = samples(0.48)
        // Distinct cinematic alert — deep brassy descending two-pulse warning
        val notes = doubleArrayOf(329.63, 220.00)
        val starts = doubleArrayOf(0.0, 0.17)
        for (i in out.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            val u = i.toDouble() / out.size
            var sum = 0.0
            for (k in notes.indices) {
                val dt = t - starts[k]
                if (dt >= 0.0 && dt < 0.26) {
                    val att = (dt / 0.008).coerceAtMost(1.0)
                    val dec = exp(-8.5 * dt)
                    val f = notes[k]
                    sum += (sin(2.0 * PI * f * dt) * 0.72 + sin(2.0 * PI * f * 1.5 * dt) * 0.22 + sin(2.0 * PI * f * 2.0 * dt) * 0.10) * att * dec
                }
            }
            val tail = if (u > 0.88) (1.0 - u) / 0.12 else 1.0
            out[i] = master(sum * 0.82 * tail, drive = 1.6)
        }
        return out
    }

    private fun genUnavailableAlert(): ShortArray {
        val out = samples(0.24)
        // Crisp soft double-bonk ("can't do that / not convertible")
        val starts = doubleArrayOf(0.0, 0.10)
        for (i in out.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            var sum = 0.0
            for (s in starts) {
                val dt = t - s
                if (dt >= 0.0 && dt < 0.09) {
                    sum += (sin(2.0 * PI * 270.0 * dt) * 0.75 + sin(2.0 * PI * 405.0 * dt) * 0.22) *
                        (dt / 0.004).coerceAtMost(1.0) * exp(-28.0 * dt)
                }
            }
            out[i] = master(sum * 0.78, drive = 1.45)
        }
        return out
    }

    private fun genNotifyCrystal(): ShortArray {
        val out = samples(0.42)
        // Sparkling dual-note crystal chime
        val notes = doubleArrayOf(987.77, 1318.51, 1975.53)
        val starts = doubleArrayOf(0.0, 0.085, 0.085)
        val weights = doubleArrayOf(0.55, 0.55, 0.22)
        for (i in out.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            val u = i.toDouble() / out.size
            var sum = 0.0
            for (k in notes.indices) {
                val dt = t - starts[k]
                if (dt >= 0.0) {
                    sum += sin(2.0 * PI * notes[k] * dt) * weights[k] * (dt / 0.004).coerceAtMost(1.0) * exp(-8.5 * dt)
                }
            }
            val tail = if (u > 0.88) (1.0 - u) / 0.12 else 1.0
            out[i] = master(sum * 0.72 * tail, drive = 1.35)
        }
        return out
    }

    private fun genRenameConfirm(): ShortArray {
        val out = samples(0.24)
        val notes = doubleArrayOf(659.25, 987.77)
        val starts = doubleArrayOf(0.0, 0.065)
        for (i in out.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            var sum = 0.0
            for (k in notes.indices) {
                val dt = t - starts[k]
                if (dt >= 0.0) {
                    sum += sin(2.0 * PI * notes[k] * dt) * (dt / 0.003).coerceAtMost(1.0) * exp(-16.0 * dt) * 0.56
                }
            }
            out[i] = master(sum, drive = 1.3)
        }
        return out
    }
}
