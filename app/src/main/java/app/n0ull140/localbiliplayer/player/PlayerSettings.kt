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

/** 横屏时的屏幕朝向（正向为顶部在左，反向为顶部在右）。 */
enum class LandscapeSide(val label: String, val shortLabel: String) {
    Standard("正向横屏 · 顶部在左", "顶部在左"),
    Reverse("反向横屏 · 顶部在右", "顶部在右"),
    ;

    val opposite: LandscapeSide
        get() = when (this) {
            Standard -> Reverse
            Reverse -> Standard
        }
}

/** 播放连播范围。 */
enum class PlaybackScope {
    Single,
    Parts,
    List,
}

/** 播放模式：统一描述连播范围与播完循环策略，消除互斥冲突。 */
enum class PlaybackMode(
    val label: String,
    val scope: PlaybackScope,
    val loops: Boolean,
) {
    StopAfterCurrent("播完暂停", PlaybackScope.Single, loops = false),
    RepeatOne("单集循环", PlaybackScope.Single, loops = true),
    SequentialParts("分 P / 合集连播", PlaybackScope.Parts, loops = false),
    LoopParts("分 P / 合集循环", PlaybackScope.Parts, loops = true),
    SequentialList("列表连播", PlaybackScope.List, loops = false),
    LoopList("列表循环", PlaybackScope.List, loops = true),
    ;

    /** 在播放页按当前视频所属组类型（合集 vs 多 P）展示语境化文案。 */
    fun displayLabel(isCollection: Boolean): String = when (this) {
        SequentialParts -> if (isCollection) "合集连播" else "分 P 连播"
        LoopParts -> if (isCollection) "合集循环" else "分 P 循环"
        else -> label
    }
}

/** 耳机上下曲按键（含蓝牙上下曲与有线耳机双击/三击）的全局功能映射。 */
enum class HeadsetButtonAction(val label: String) {
    SwitchTrack("切换上/下一集"),
    SeekIncrement("快进 / 快退"),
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

    /** 横屏时的屏幕朝向（播放页换边会同步记住）。 */
    var landscapeSide: LandscapeSide
        get() = parseSettingEnum(prefs.getString(KEY_LANDSCAPE_SIDE, null), LandscapeSide.Standard)
        set(value) {
            prefs.edit { putString(KEY_LANDSCAPE_SIDE, value.name) }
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

    /** 默认播放模式（播放页切换会同步记住）。 */
    var playbackMode: PlaybackMode
        get() = parseSettingEnum(prefs.getString(KEY_PLAYBACK_MODE, null), PlaybackMode.StopAfterCurrent)
        set(value) {
            prefs.edit { putString(KEY_PLAYBACK_MODE, value.name) }
        }

    /** 耳机线控上下曲按键的全局功能映射。 */
    var headsetButtonAction: HeadsetButtonAction
        get() = parseSettingEnum(
            prefs.getString(KEY_HEADSET_BUTTON_ACTION, null),
            HeadsetButtonAction.SwitchTrack,
        )
        set(value) {
            prefs.edit { putString(KEY_HEADSET_BUTTON_ACTION, value.name) }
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
        const val KEY_LANDSCAPE_SIDE = "landscapeSide"
        const val KEY_AUTO_RESUME = "autoResume"
        const val KEY_SUBTITLES_ENABLED = "subtitlesEnabled"
        const val KEY_BACKGROUND_PLAYBACK = "backgroundPlayback"
        const val KEY_PLAYBACK_MODE = "playbackMode"
        const val KEY_HEADSET_BUTTON_ACTION = "headsetButtonAction"
        const val KEY_MISSING_VIDEO_ACTION = "missingVideoAction"
    }
}
