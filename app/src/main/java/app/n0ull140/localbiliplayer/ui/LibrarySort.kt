package app.n0ull140.localbiliplayer.ui

import android.icu.text.Collator
import androidx.annotation.StringRes
import app.n0ull140.localbiliplayer.R
import app.n0ull140.localbiliplayer.model.VideoItem
import java.util.Locale

internal enum class LibrarySort(
    @get:StringRes val label: Int,
) {
    NEWEST_FIRST(R.string.library_latest_first),
    OLDEST_FIRST(R.string.library_oldest_first),
    SHORTEST_FIRST(R.string.library_shortest_first),
    LONGEST_FIRST(R.string.library_longest_first),
    TITLE_ASCENDING(R.string.library_title_ascending),
    TITLE_DESCENDING(R.string.library_title_descending),
    OWNER_ASCENDING(R.string.library_owner_ascending),
    OWNER_DESCENDING(R.string.library_owner_descending),
    ;

    fun comparator(): Comparator<VideoItem> = when (this) {
        NEWEST_FIRST -> compareNumbers(reverseOrder(), VideoItem::timeCreateStamp)
        OLDEST_FIRST -> compareNumbers(naturalOrder(), VideoItem::timeCreateStamp)
        SHORTEST_FIRST -> compareNumbers(naturalOrder(), VideoItem::durationMs)
        LONGEST_FIRST -> compareNumbers(reverseOrder(), VideoItem::durationMs)
        TITLE_ASCENDING -> compareText(descending = false, VideoItem::title)
        TITLE_DESCENDING -> compareText(descending = true, VideoItem::title)
        OWNER_ASCENDING -> compareText(descending = false, VideoItem::ownerName)
        OWNER_DESCENDING -> compareText(descending = true, VideoItem::ownerName)
    }
}

private fun compareNumbers(
    order: Comparator<Long>,
    value: (VideoItem) -> Long,
): Comparator<VideoItem> = compareBy(nullsLast(order)) { video -> value(video).takeIf { it > 0 } }

internal fun createPinyinTextComparator(descending: Boolean): Comparator<String> {
    val collator = Collator.getInstance(Locale.forLanguageTag("zh-u-co-pinyin"))
    collator.strength = Collator.SECONDARY
    val ascending = Comparator<String> { first, second -> collator.compare(first, second) }
    return if (descending) ascending.reversed() else ascending
}

private fun compareText(
    descending: Boolean,
    value: (VideoItem) -> String,
): Comparator<VideoItem> {
    val order = createPinyinTextComparator(descending)
    return compareBy(nullsLast(order)) { video -> value(video).trim().ifEmpty { null } }
}
