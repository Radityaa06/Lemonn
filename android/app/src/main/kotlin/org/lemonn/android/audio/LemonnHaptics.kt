// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

enum class HapticCue {
    LIGHT_TICK,
    TAB_SNAP,
    SLICE_POP,
    HEAVY_THUD,
    BLADE_SLASH,
    SPLASH_BURST,
    LOCK_IN,
    SUCCESS,
    ERROR_BUZZ,
}

/**
 * Cinema-synced tactile haptic engine matching LemonnSound cues.
 * Respects both the in-app "Sound effects" / feedback preference and hardware capability.
 */
object LemonnHaptics {
    @Volatile
    private var appContext: Context? = null

    @Volatile
    var enabled: Boolean = true

    fun init(context: Context, initialEnabled: Boolean) {
        appContext = context.applicationContext
        enabled = initialEnabled
    }

    private fun vibrator(): Vibrator? {
        val ctx = appContext ?: return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()?.takeIf { it.hasVibrator() }
    }

    fun play(cue: HapticCue) {
        if (!enabled) return
        val vib = vibrator() ?: return
        runCatching {
            val effect = when (cue) {
                HapticCue.LIGHT_TICK -> VibrationEffect.createOneShot(14, 70)
                HapticCue.TAB_SNAP -> VibrationEffect.createOneShot(20, 110)
                HapticCue.SLICE_POP -> VibrationEffect.createOneShot(28, 160)
                HapticCue.HEAVY_THUD -> VibrationEffect.createOneShot(68, 255)
                HapticCue.BLADE_SLASH -> VibrationEffect.createWaveform(
                    longArrayOf(0, 18, 22, 34),
                    intArrayOf(0, 220, 0, 255),
                    -1,
                )
                HapticCue.SPLASH_BURST -> VibrationEffect.createWaveform(
                    longArrayOf(0, 14, 28, 16, 26, 12),
                    intArrayOf(0, 150, 0, 120, 0, 90),
                    -1,
                )
                HapticCue.LOCK_IN -> VibrationEffect.createOneShot(45, 210)
                HapticCue.SUCCESS -> VibrationEffect.createWaveform(
                    longArrayOf(0, 22, 42, 40),
                    intArrayOf(0, 160, 0, 240),
                    -1,
                )
                HapticCue.ERROR_BUZZ -> VibrationEffect.createWaveform(
                    longArrayOf(0, 55, 45, 70),
                    intArrayOf(0, 230, 0, 200),
                    -1,
                )
            }
            vib.vibrate(effect)
        }
    }
}
