package app.n0ull140.localbiliplayer.ui

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import kotlin.math.roundToInt

/** 竖直手势可调的两类设备量。 */
internal enum class DeviceChannel {
    Brightness,
    Volume,
}

/**
 * 播放页亮度/音量的平台接缝。
 * 接口只表达“当前值、写入目标、退出恢复”，把 window.attributes 与 AudioManager 的细节留在实现内。
 */
internal interface PlayerDeviceControls {
    /** 当前有效值 0..1；不可调时返回 null。 */
    fun currentFraction(channel: DeviceChannel): Float?

    /** 写入目标并返回可展示的实际值。 */
    fun applyFraction(
        channel: DeviceChannel,
        fraction: Float,
    ): Float

    /** 离开播放页时恢复进入时的窗口亮度（包含 -1 = 跟随系统）。 */
    fun restoreBrightness()
}

/**
 * 单 Activity 的 Android 实现：
 * - 亮度使用 window 覆盖值，退出时恢复原值，避免亮度泄漏到列表/设置页；
 * - 自动亮度下与 B 站一致，仍以系统手动亮度值作为锚点，不做模式判断；
 * - 音量使用 STREAM_MUSIC，flags=0 不弹系统音量 UI，DND 拒绝时回读实际值。
 * 所有调用都来自 Compose 指针协程，保持主线程。
 */
internal class AndroidPlayerDeviceControls(
    private val activity: Activity,
) : PlayerDeviceControls {
    private val window = activity.window
    private val baselineBrightness = window.attributes.screenBrightness
    private val audioManager = activity.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    override fun currentFraction(channel: DeviceChannel): Float? =
        when (channel) {
            DeviceChannel.Brightness -> currentBrightness()
            DeviceChannel.Volume -> currentVolumeFraction()
        }

    override fun applyFraction(
        channel: DeviceChannel,
        fraction: Float,
    ): Float =
        when (channel) {
            DeviceChannel.Brightness -> applyBrightness(fraction)
            DeviceChannel.Volume -> applyVolume(fraction)
        }

    override fun restoreBrightness() {
        setWindowBrightness(baselineBrightness)
    }

    private fun setWindowBrightness(value: Float) {
        val attributes = window.attributes
        attributes.screenBrightness = value
        try {
            window.attributes = attributes
        } catch (_: Exception) {
            // 个别 ROM 拒绝修改窗口亮度；手势仍能展示目标值，不把异常抛进指针协程。
        }
    }

    private fun currentBrightness(): Float {
        val windowBrightness = window.attributes.screenBrightness
        val manualBrightness =
            Settings.System.getInt(
                activity.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                DEFAULT_SYSTEM_BRIGHTNESS,
            )
        return resolveBrightnessAnchor(windowBrightness, manualBrightness)
    }

    private fun applyBrightness(fraction: Float): Float {
        val target = fraction.coerceIn(GESTURE_MIN_BRIGHTNESS, 1f)
        setWindowBrightness(target)
        return target
    }

    private fun currentVolumeFraction(): Float? {
        val audio = audioManager ?: return null
        if (audio.isVolumeFixed) return null
        return resolveVolumeFraction(
            index = audio.getStreamVolume(AudioManager.STREAM_MUSIC),
            max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
        )
    }

    private fun applyVolume(fraction: Float): Float {
        val audio = audioManager ?: return 0f
        if (audio.isVolumeFixed) return currentVolumeFraction() ?: 0f
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val targetIndex = resolveVolumeIndex(fraction, max) ?: return currentVolumeFraction() ?: 0f
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, 0)
        } catch (_: SecurityException) {
            // 勿扰模式等场景可能拒绝调整；回读实际值，不假装成功。
        }
        return currentVolumeFraction() ?: 0f
    }
}

/** 窗口覆盖值优先；否则用系统手动亮度。B 站同样不区分自动亮度模式。 */
internal fun resolveBrightnessAnchor(
    windowBrightness: Float,
    manualBrightness255: Int,
): Float {
    if (windowBrightness >= 0f && windowBrightness.isFinite()) {
        return windowBrightness.coerceIn(0f, 1f)
    }
    return manualBrightness255.coerceIn(1, 255) / 255f
}

internal fun resolveVolumeFraction(
    index: Int,
    max: Int,
): Float? {
    if (max <= 0 || index < 0) return null
    return (index.toFloat() / max).coerceIn(0f, 1f)
}

internal fun resolveVolumeIndex(
    fraction: Float,
    max: Int,
): Int? {
    if (max <= 0 || !fraction.isFinite()) return null
    return (fraction.coerceIn(0f, 1f) * max).roundToInt().coerceIn(0, max)
}

private const val DEFAULT_SYSTEM_BRIGHTNESS = 128
