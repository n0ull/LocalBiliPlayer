package app.n0ull140.localbiliplayer.ui

import android.net.Uri
import app.n0ull140.localbiliplayer.model.VideoItem
import app.n0ull140.localbiliplayer.player.PlaybackProgressStore

/** 首页列表展示项：同一 aid 下的多个缓存分 P 合并为一组，单 P 时只有 1 个元素。 */
internal data class VideoGroup(
    val aid: String,
    val parts: List<VideoItem>,
) {
    val primary: VideoItem get() = parts.first()
    val isMultiPart: Boolean get() = parts.size > 1
    val partCount: Int get() = parts.size
    val key: String get() = "group_$aid"
    val title: String get() = primary.title
    val ownerName: String get() = primary.ownerName
    val coverUri: Uri? get() = parts.firstNotNullOfOrNull { it.coverUri }
    val qualityLabel: String get() = parts.firstOrNull { it.qualityLabel.isNotBlank() }?.qualityLabel.orEmpty()
    val totalDurationMs: Long get() = parts.sumOf { it.durationMs.coerceAtLeast(0L) }
    val latestCreateStamp: Long get() = parts.maxOfOrNull { it.timeCreateStamp } ?: 0L
    val earliestCreateStamp: Long
        get() = parts.mapNotNull { it.timeCreateStamp.takeIf { ts -> ts > 0L } }.minOrNull() ?: 0L
    val durationText: String? get() = totalDurationMs.takeIf { it > 0L }?.let(::formatDuration)
    val singlePartBadge: String?
        get() = if (!isMultiPart && primary.pageIndex > 1) primary.partDisplayLabel else null

    fun partsMatchingTitle(query: String): List<VideoItem> {
        val keyword = query.trim()
        if (keyword.isEmpty() || title.contains(keyword, ignoreCase = true)) return emptyList()
        return parts.filter { it.partTitle.contains(keyword, ignoreCase = true) }
    }
}

internal fun groupLibraryVideos(videos: List<VideoItem>): List<VideoGroup> =
    groupPartsByAid(
        items = videos,
        aidOf = VideoItem::aid,
        pageIndexOf = VideoItem::pageIndex,
        cidOf = VideoItem::cid,
    ).map { (aid, parts) -> VideoGroup(aid = aid, parts = parts) }

internal fun sortVideoGroups(groups: List<VideoGroup>, sort: LibrarySort): List<VideoGroup> = when (sort) {
    LibrarySort.NEWEST_FIRST -> sortByNumber(groups, descending = true, VideoGroup::latestCreateStamp)
    LibrarySort.OLDEST_FIRST -> sortByNumber(groups, descending = false, VideoGroup::earliestCreateStamp)
    LibrarySort.SHORTEST_FIRST -> sortByNumber(groups, descending = false, VideoGroup::totalDurationMs)
    LibrarySort.LONGEST_FIRST -> sortByNumber(groups, descending = true, VideoGroup::totalDurationMs)
    LibrarySort.TITLE_ASCENDING -> sortGroupsByText(groups, descending = false, VideoGroup::title)
    LibrarySort.TITLE_DESCENDING -> sortGroupsByText(groups, descending = true, VideoGroup::title)
    LibrarySort.OWNER_ASCENDING -> sortGroupsByText(groups, descending = false, VideoGroup::ownerName)
    LibrarySort.OWNER_DESCENDING -> sortGroupsByText(groups, descending = true, VideoGroup::ownerName)
}

internal fun filterVideoGroups(
    groups: List<VideoGroup>,
    filter: LibraryFilter,
    query: String,
): List<VideoGroup> {
    if (query.isBlank() && !filter.isActive) return groups
    return groups.filter { group ->
        matchesGroupQueryAndFilter(
            title = group.title,
            parts = group.parts,
            partTitleOf = VideoItem::partTitle,
            query = query,
            isFilterActive = filter.isActive,
            partMatchesFilter = filter::matches,
        )
    }
}

/**
 * 将当前首页可见分组展平为播放队列快照：
 * 保留分组顺序与组内分 P 顺序；若开启筛选或仅命中子分 P 标题，则只收录匹配的分 P。
 */
internal fun flattenPlaybackQueue(
    groups: List<VideoGroup>,
    filter: LibraryFilter,
    query: String,
): List<VideoItem> = flattenGroupParts(
    groups = groups,
    titleOf = VideoGroup::title,
    partsOf = VideoGroup::parts,
    partTitleOf = VideoItem::partTitle,
    query = query,
    isFilterActive = filter.isActive,
    partMatchesFilter = filter::matches,
)

internal fun <G, P> flattenGroupParts(
    groups: List<G>,
    titleOf: (G) -> String,
    partsOf: (G) -> List<P>,
    partTitleOf: (P) -> String,
    query: String,
    isFilterActive: Boolean,
    partMatchesFilter: (P) -> Boolean,
): List<P> {
    val keyword = query.trim()
    return buildList {
        for (group in groups) {
            val allParts = partsOf(group)
            val titleMatched = keyword.isEmpty() || titleOf(group).contains(keyword, ignoreCase = true)
            for (part in allParts) {
                if (isFilterActive && !partMatchesFilter(part)) continue
                if (!titleMatched && !partTitleOf(part).contains(keyword, ignoreCase = true)) continue
                add(part)
            }
        }
    }
}

internal fun pickDefaultPart(
    group: VideoGroup,
    progressStore: PlaybackProgressStore,
    autoResume: Boolean,
): VideoItem {
    if (!autoResume || !group.isMultiPart) return group.primary
    return pickDefaultPartFrom(
        parts = group.parts,
        cidOf = VideoItem::cid,
        hasSavedProgress = { part -> progressStore.load(part) != null },
        lastPlayedCid = progressStore.lastPlayedCid(group.aid),
    )
}

internal fun <T> groupPartsByAid(
    items: List<T>,
    aidOf: (T) -> String,
    pageIndexOf: (T) -> Int,
    cidOf: (T) -> String,
): List<Pair<String, List<T>>> {
    if (items.isEmpty()) return emptyList()
    val partOrder = compareBy(pageIndexOf).thenBy(cidOf)
    return items.groupBy(aidOf).map { (aid, parts) ->
        aid to parts.sortedWith(partOrder)
    }
}

internal fun <T> matchesGroupQueryAndFilter(
    title: String,
    parts: List<T>,
    partTitleOf: (T) -> String,
    query: String,
    isFilterActive: Boolean,
    partMatchesFilter: (T) -> Boolean,
): Boolean {
    val keyword = query.trim()
    val matchesKeyword = keyword.isEmpty() ||
        title.contains(keyword, ignoreCase = true) ||
        parts.any { partTitleOf(it).contains(keyword, ignoreCase = true) }
    val matchesFilter = !isFilterActive || parts.any(partMatchesFilter)
    return matchesKeyword && matchesFilter
}

internal fun <T> pickDefaultPartFrom(
    parts: List<T>,
    cidOf: (T) -> String,
    hasSavedProgress: (T) -> Boolean,
    lastPlayedCid: String?,
): T {
    if (lastPlayedCid != null) {
        val lastPart = parts.firstOrNull { cidOf(it) == lastPlayedCid && hasSavedProgress(it) }
        if (lastPart != null) return lastPart
    }
    return parts.firstOrNull(hasSavedProgress) ?: parts.first()
}

private fun sortGroupsByText(
    groups: List<VideoGroup>,
    descending: Boolean,
    valueOf: (VideoGroup) -> String,
): List<VideoGroup> {
    val order = createPinyinTextComparator(descending)
    return groups.sortedWith(compareBy(nullsLast(order)) { group -> valueOf(group).trim().ifEmpty { null } })
}
