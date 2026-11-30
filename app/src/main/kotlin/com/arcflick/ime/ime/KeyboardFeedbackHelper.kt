package com.arcflick.ime.ime

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import com.arcflick.ime.model.ArcConfig
import com.arcflick.ime.model.HapticStrength

/**
 * ハプティクス振動・キー操作音を統一管理するヘルパー。
 * - 振動: Vibrator / VibratorManager の VibrationEffect を使用して 弱め / 標準 / 強め を確実に再現
 * - 音: AudioManager.playSoundEffect に明示的な音量を渡し、システム音量（マナーモード尊重）で確実に再生
 */
object KeyboardFeedbackHelper {

  enum class KeySoundType {
    STANDARD,
    SPACE,
    DELETE,
    RETURN,
  }

  fun playKeyPress(
    view: View,
    config: ArcConfig,
    soundType: KeySoundType = KeySoundType.STANDARD,
  ) {
    performVibrate(view, config.hapticStrength, isLightTick = false)
    if (config.enableKeySound) {
      playSound(view.context, soundType, config.keySoundVolumePercent)
    }
  }

  fun playFlickChange(view: View, config: ArcConfig) {
    if (!config.enableFlickHaptic || config.hapticStrength == HapticStrength.OFF) return
    performVibrate(view, config.hapticStrength, isLightTick = true)
  }

  fun playStepTick(view: View, config: ArcConfig) {
    if (config.hapticStrength == HapticStrength.OFF) return
    performVibrate(view, config.hapticStrength, isLightTick = true)
  }

  private fun getVibrator(context: Context): Vibrator? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
      vm?.defaultVibrator
    } else {
      @Suppress("DEPRECATION")
      context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
  }

  private fun performVibrate(view: View, strength: HapticStrength, isLightTick: Boolean) {
    if (strength == HapticStrength.OFF) return

    val vibrator = getVibrator(view.context)
    if (vibrator != null && vibrator.hasVibrator()) {
      val (durationMs, amplitude) = if (isLightTick) {
        when (strength) {
          HapticStrength.OFF -> return
          HapticStrength.LIGHT -> 6L to 45
          HapticStrength.MEDIUM -> 9L to 80
          HapticStrength.STRONG -> 13L to 130
        }
      } else {
        when (strength) {
          HapticStrength.OFF -> return
          HapticStrength.LIGHT -> 10L to 65
          HapticStrength.MEDIUM -> 18L to 135
          HapticStrength.STRONG -> 28L to 220
        }
      }
      val ok = runCatching {
        val amp = if (vibrator.hasAmplitudeControl()) amplitude else VibrationEffect.DEFAULT_AMPLITUDE
        vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amp))
        true
      }.getOrDefault(false)
      if (ok) return
    }

    // フォールバック
    val constant = when (strength) {
      HapticStrength.OFF -> return
      HapticStrength.LIGHT -> HapticFeedbackConstants.CLOCK_TICK
      HapticStrength.MEDIUM -> HapticFeedbackConstants.KEYBOARD_TAP
      HapticStrength.STRONG -> HapticFeedbackConstants.VIRTUAL_KEY
    }
    view.performHapticFeedback(constant)
  }

  private fun playSound(context: Context, soundType: KeySoundType, volumePercent: Int) {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
    // マナーモード・サイレント時は鳴らさない
    if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
    val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_SYSTEM)
    val curVol = am.getStreamVolume(AudioManager.STREAM_SYSTEM)
    if (maxVol <= 0 || curVol <= 0) return

    // システム音量の割合 × アプリ設定の音量倍率で自然な打鍵音量を算出
    val sysRatio = (curVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
    val userScale = (volumePercent.coerceIn(10, 100) / 100f)
    val finalVol = (sysRatio * userScale * 0.65f).coerceIn(0.02f, 1f)

    val effect = when (soundType) {
      KeySoundType.STANDARD -> AudioManager.FX_KEYPRESS_STANDARD
      KeySoundType.SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR
      KeySoundType.DELETE -> AudioManager.FX_KEYPRESS_DELETE
      KeySoundType.RETURN -> AudioManager.FX_KEYPRESS_RETURN
    }
    am.playSoundEffect(effect, finalVol)
  }
}
