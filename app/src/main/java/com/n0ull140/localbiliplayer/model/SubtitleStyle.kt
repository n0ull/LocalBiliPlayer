package com.n0ull140.localbiliplayer.model

import kotlin.math.roundToInt

/** 字幕显示外观预设。 */
enum class SubtitleAppearance(val label: String) {
    TranslucentBlack("半透明黑底"),
    SolidBlack("深黑底"),
    OutlineWhite("无底黑边"),
    OutlineYellow("黄字黑边"),
}

/** 字幕垂直位置档位。 */
enum class SubtitlePosition(val label: String) {
    Low("偏低"),
    Standard("标准"),
    High("偏高"),
}

/** 字幕样式方案（内置预设或用户自定义）。 */
data class SubtitleStyleProfile(
    val id: String,
    val name: String,
    val fontSizeSp: Int,
    val appearance: SubtitleAppearance,
    val position: SubtitlePosition,
    val builtIn: Boolean = false,
)

/** 内置字幕样式方案与参数边界。 */
object SubtitleStyleDefaults {
    const val MIN_FONT_SIZE = 14
    const val MAX_FONT_SIZE = 32
    const val FONT_SIZE_STEP = 2
    const val MAX_PROFILE_NAME_LENGTH = 20

    const val DEFAULT_ID = "builtin_default"
    const val LARGE_ID = "builtin_large"
    const val LARGE_OUTLINE_ID = "builtin_large_outline"

    val Default = SubtitleStyleProfile(
        id = DEFAULT_ID,
        name = "默认",
        fontSizeSp = 16,
        appearance = SubtitleAppearance.TranslucentBlack,
        position = SubtitlePosition.Standard,
        builtIn = true,
    )

    val Large = SubtitleStyleProfile(
        id = LARGE_ID,
        name = "默认大字号",
        fontSizeSp = 22,
        appearance = SubtitleAppearance.TranslucentBlack,
        position = SubtitlePosition.Standard,
        builtIn = true,
    )

    val LargeOutline = SubtitleStyleProfile(
        id = LARGE_OUTLINE_ID,
        name = "大字号无底",
        fontSizeSp = 22,
        appearance = SubtitleAppearance.OutlineWhite,
        position = SubtitlePosition.Standard,
        builtIn = true,
    )

    val BuiltInProfiles: List<SubtitleStyleProfile> = listOf(Default, Large, LargeOutline)

    fun sanitizeFontSize(size: Int): Int {
        val clamped = size.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)
        val steps = ((clamped - MIN_FONT_SIZE).toFloat() / FONT_SIZE_STEP).roundToInt()
        return (MIN_FONT_SIZE + steps * FONT_SIZE_STEP).coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)
    }

    fun sanitizeName(raw: String): String = takeCodePoints(raw.trim(), MAX_PROFILE_NAME_LENGTH)

    fun nameLength(name: String): Int = name.codePointCount(0, name.length)

    fun formatCopyName(baseName: String, suffix: String): String {
        val maxBaseLength = (MAX_PROFILE_NAME_LENGTH - nameLength(suffix)).coerceAtLeast(0)
        val trimmedBase = takeCodePoints(baseName.trim(), maxBaseLength).trimEnd()
        return sanitizeName("$trimmedBase$suffix")
    }

    fun summary(profile: SubtitleStyleProfile): String =
        "${profile.name} · ${profile.fontSizeSp} · ${profile.appearance.label}"

    private fun takeCodePoints(text: String, maxCodePoints: Int): String {
        if (maxCodePoints <= 0 || text.isEmpty()) return ""
        var index = 0
        var count = 0
        while (index < text.length && count < maxCodePoints) {
            index += Character.charCount(text.codePointAt(index))
            count++
        }
        return text.substring(0, index)
    }
}
