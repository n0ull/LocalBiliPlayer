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

/** 点击已删除的缓存视频时，对缓存列表中该条目的处理方式。 */
enum class MissingVideoAction(val label: String) {
    RemoveFromList("从缓存列表中删除"),
    KeepInList("保留在缓存列表中"),
    ;

    val shouldRemoveFromList: Boolean get() = this == RemoveFromList
}

internal inline fun <reified T : Enum<T>> parseSettingEnum(raw: String?, default: T): T =
    enumValues<T>().firstOrNull { it.name == raw } ?: default

/**
 * 播放设置，持久化到 SharedPreferences。
 * 新增设置项时：加枚举/属性 + 在设置页登记即可。
 */
class PlayerSettings(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var resizeMode: ResizeMode
        get() = parseSettingEnum(prefs.getString(KEY_RESIZE, null), ResizeMode.Fit)
        set(value) {
            prefs.edit { putString(KEY_RESIZE, value.name) }
        }

    /** 竖屏视频的默认方向。 */
    var portraitDefault: ScreenOrientation
        get() = parseSettingEnum(prefs.getString(KEY_PORTRAIT, null), ScreenOrientation.Portrait)
        set(value) {
            prefs.edit { putString(KEY_PORTRAIT, value.name) }
        }

    /** 横屏视频的默认方向。 */
    var landscapeDefault: ScreenOrientation
        get() = parseSettingEnum(prefs.getString(KEY_LANDSCAPE, null), ScreenOrientation.Landscape)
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

    /** 切到后台或锁屏时继续播放音频并展示媒体通知（播放页切换会同步记住）。 */
    var backgroundPlayback: Boolean
        get() = prefs.getBoolean(KEY_BACKGROUND_PLAYBACK, false)
        set(value) {
            prefs.edit { putBoolean(KEY_BACKGROUND_PLAYBACK, value) }
        }

    /** 点击已删除的缓存视频时，从缓存列表删除或保留。 */
    var missingVideoAction: MissingVideoAction
        get() = parseSettingEnum(prefs.getString(KEY_MISSING_VIDEO_ACTION, null), MissingVideoAction.RemoveFromList)
        set(value) {
            prefs.edit { putString(KEY_MISSING_VIDEO_ACTION, value.name) }
        }

    private companion object {
        const val PREFS_NAME = "player"
        const val KEY_RESIZE = "resizeMode"
        const val KEY_PORTRAIT = "portraitDefault"
        const val KEY_LANDSCAPE = "landscapeDefault"
        const val KEY_AUTO_RESUME = "autoResume"
        const val KEY_SUBTITLES_ENABLED = "subtitlesEnabled"
        const val KEY_BACKGROUND_PLAYBACK = "backgroundPlayback"
        const val KEY_MISSING_VIDEO_ACTION = "missingVideoAction"
    }
}
