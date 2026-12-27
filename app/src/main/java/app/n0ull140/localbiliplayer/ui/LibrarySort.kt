package app.n0ull140.localbiliplayer.ui

import android.icu.text.Collator
import androidx.annotation.StringRes
import app.n0ull140.localbiliplayer.R
import java.util.Locale

internal enum class LibrarySort(
    @get:StringRes val label: Int,
) {
    NEWEST_FIRST(R.string.library_latest_first),
    OLDEST_FIRST(R.string.library_oldest_first),
    SHORTEST_FIRST(R.string.library_shortest_first),
    LONGEST_FIRST(R.string.library_longest_first),
    SMALLEST_FIRST(R.string.library_smallest_first),
    LARGEST_FIRST(R.string.library_largest_first),
    TITLE_ASCENDING(R.string.library_title_ascending),
    TITLE_DESCENDING(R.string.library_title_descending),
    OWNER_ASCENDING(R.string.library_owner_ascending),
    OWNER_DESCENDING(R.string.library_owner_descending),
}

internal fun <T> sortByNumber(
    items: List<T>,
    descending: Boolean,
    valueOf: (T) -> Long,
): List<T> {
    val order: Comparator<Long> = if (descending) reverseOrder() else naturalOrder()
    return items.sortedWith(compareBy(nullsLast(order)) { item -> valueOf(item).takeIf { it > 0L } })
}

internal fun createPinyinTextComparator(descending: Boolean): Comparator<String> {
    val collator = Collator.getInstance(Locale.forLanguageTag("zh-u-co-pinyin"))
    collator.strength = Collator.SECONDARY
    val ascending = Comparator<String> { first, second -> collator.compare(first, second) }
    return if (descending) ascending.reversed() else ascending
}
