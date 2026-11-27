package app.n0ull140.localbiliplayer.player

import android.content.Context
import androidx.core.content.edit

/** 视频画面的适应模式（对应 Media3 PlayerView 的 resizeMode）。 */
enum class ResizeMode(val label: String, val shortLabel: String) {
    /** 同比例缩放，完整显示（留黑边）。 */
    Fit("同比例适应（完整显示）", "适应"),

    /** 拉伸铺满，可能变形。 */
    Fill("拉伸铺满（可能变形）", "铺满"),

    /** 裁剪铺满，不变形。 */
    Zoom("裁剪铺满（不变形）", "裁剪"),
}

/** 屏幕方向。 */
enum class ScreenOrientation(val label: String) {
    Portrait("竖屏"),
    Landscape("横屏"),
}

/**
 * 播放设置，持久化到 SharedPreferences。
 * 新增设置项时：加枚举/属性 + 在设置页登记即可。
 */
class PlayerSettings(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var resizeMode: ResizeMode
        get() = ResizeMode.valueOf(prefs.getString(KEY_RESIZE, ResizeMode.Fit.name)!!)
        set(value) {
            prefs.edit { putString(KEY_RESIZE, value.name) }
        }

    /** 竖屏视频的默认方向。 */
    var portraitDefault: ScreenOrientation
        get() = ScreenOrientation.valueOf(prefs.getString(KEY_PORTRAIT, ScreenOrientation.Portrait.name)!!)
        set(value) {
            prefs.edit { putString(KEY_PORTRAIT, value.name) }
        }

    /** 横屏视频的默认方向。 */
    var landscapeDefault: ScreenOrientation
        get() = ScreenOrientation.valueOf(prefs.getString(KEY_LANDSCAPE, ScreenOrientation.Landscape.name)!!)
        set(value) {
            prefs.edit { putString(KEY_LANDSCAPE, value.name) }
        }

    /** 打开视频时自动从上次播放位置续播。 */
    var autoResume: Boolean
        get() = prefs.getBoolean(KEY_AUTO_RESUME, true)
        set(value) {
            prefs.edit { putBoolean(KEY_AUTO_RESUME, value) }
        }

    /** 有本地字幕时默认开启字幕（播放页手动切换会同步记住）。 */
    var subtitlesEnabled: Boolean
        get() = prefs.getBoolean(KEY_SUBTITLES_ENABLED, true)
        set(value) {
            prefs.edit { putBoolean(KEY_SUBTITLES_ENABLED, value) }
        }

    private companion object {
        const val PREFS_NAME = "player"
        const val KEY_RESIZE = "resizeMode"
        const val KEY_PORTRAIT = "portraitDefault"
        const val KEY_LANDSCAPE = "landscapeDefault"
        const val KEY_AUTO_RESUME = "autoResume"
        const val KEY_SUBTITLES_ENABLED = "subtitlesEnabled"
    }
}
