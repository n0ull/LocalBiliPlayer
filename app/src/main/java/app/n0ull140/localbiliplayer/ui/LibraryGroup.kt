package app.n0ull140.localbiliplayer.ui

import android.net.Uri
import app.n0ull140.localbiliplayer.model.VideoCollection
import app.n0ull140.localbiliplayer.model.VideoItem
import app.n0ull140.localbiliplayer.player.PlaybackProgressStore

/** 首页与播放页组内的一条已缓存视频及其展示元信息（分 P 或合集单层展平条目）。 */
internal data class GroupVideoEntry(
    val video: VideoItem,
    val badge: String,
    val displayTitle: String,
    val episodeNumber: Int? = null,
)

/**
 * 首页列表展示项：
 * - 普通单 P / 多 P 视频：同一 aid 下的缓存分 P 合并为一组；
 * - 合集：本地命中 >= 2 条不同 aid 时归为一组，并按原合集顺序单层展平。
 */
internal data class VideoGroup(
    val aid: String,
    val parts: List<VideoItem>,
    val collection: VideoCollection? = null,
    val recordedCollectionId: String? = null,
    val entries: List<GroupVideoEntry> = defaultEntriesForParts(parts),
) {
    val isCollection: Boolean get() = collection != null
    val primary: VideoItem get() = parts.first()
    val isMultiPart: Boolean get() = parts.size > 1
    val partCount: Int get() = parts.size
    val key: String get() = if (collection != null) "col_${collection.id}" else "group_$aid"
    val title: String get() = collection?.title?.takeIf { it.isNotBlank() } ?: primary.title
    val ownerName: String
        get() = collection?.ownerName?.takeIf { it.isNotBlank() } ?: primary.ownerName
    val coverUri: Uri? get() = parts.firstNotNullOfOrNull { it.coverUri }
    val qualityLabel: String get() = parts.firstOrNull { it.qualityLabel.isNotBlank() }?.qualityLabel.orEmpty()
    val totalDurationMs: Long get() = parts.sumOf { it.durationMs.coerceAtLeast(0L) }
    val latestCreateStamp: Long get() = parts.maxOfOrNull { it.timeCreateStamp } ?: 0L
    val earliestCreateStamp: Long
        get() = parts.mapNotNull { it.timeCreateStamp.takeIf { ts -> ts > 0L } }.minOrNull() ?: 0L
    val durationText: String? get() = totalDurationMs.takeIf { it > 0L }?.let(::formatDuration)
    val totalSizeBytes: Long get() = parts.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    val sizeText: String? get() = totalSizeBytes.takeIf { it > 0L }?.let(::formatFileSize)
    val singlePartBadge: String?
        get() = if (!isCollection && !isMultiPart && primary.pageIndex > 1) primary.partDisplayLabel else null
    val managedCollectionId: String? get() = collection?.id ?: recordedCollectionId

    fun entryFor(video: VideoItem): GroupVideoEntry? =
        entries.firstOrNull { it.video.aid == video.aid && it.video.cid == video.cid }

    fun partsMatchingTitle(query: String): List<VideoItem> {
        val keyword = query.trim()
        if (keyword.isEmpty() || title.contains(keyword, ignoreCase = true)) return emptyList()
        return entries
            .filter { entry -> entrySearchText(entry, isCollection).contains(keyword, ignoreCase = true) }
            .map(GroupVideoEntry::video)
    }
}

internal fun groupLibraryVideos(
    videos: List<VideoItem>,
    collections: List<VideoCollection> = emptyList(),
): List<VideoGroup> {
    val groupedByAid = groupPartsByAid(
        items = videos,
        aidOf = VideoItem::aid,
        pageIndexOf = VideoItem::pageIndex,
        cidOf = VideoItem::cid,
    )
    if (groupedByAid.isEmpty()) return emptyList()
    if (collections.isEmpty()) {
        return groupedByAid.map { (aid, parts) -> VideoGroup(aid = aid, parts = parts) }
    }

    val partsByAid = groupedByAid.toMap()
    val aidToCollection = buildMap {
        for (col in collections) {
            for (epAid in col.orderedAids) {
                put(epAid, col)
            }
        }
    }
    val activeCollectionIds = collections
        .filter { col -> col.orderedAids.count { it in partsByAid } >= MIN_COLLECTION_LOCAL_HITS }
        .mapTo(HashSet(), VideoCollection::id)

    val emittedCollections = HashSet<String>()
    return buildList {
        for ((aid, parts) in groupedByAid) {
            val col = aidToCollection[aid]
            if (col != null && col.id in activeCollectionIds) {
                if (!emittedCollections.add(col.id)) continue
                val entries = buildCollectionEntries(col, partsByAid)
                if (entries.isEmpty()) continue
                add(
                    VideoGroup(
                        aid = entries.first().video.aid,
                        parts = entries.map(GroupVideoEntry::video),
                        collection = col,
                        entries = entries,
                    ),
                )
            } else {
                add(
                    VideoGroup(
                        aid = aid,
                        parts = parts,
                        recordedCollectionId = col?.id,
                    ),
                )
            }
        }
    }
}

internal fun formatCollectionBadge(episodeNumber: Int, pageIndex: Int, isNestedMultiPart: Boolean): String =
    if (isNestedMultiPart || pageIndex > 1) "E$episodeNumber·P$pageIndex" else "E$episodeNumber"

internal fun formatCollectionEntryTitle(
    videoTitle: String,
    partTitle: String,
    episodeNumber: Int,
    pageIndex: Int,
    isNestedMultiPart: Boolean,
): String {
    val cleanTitle = videoTitle.trim()
    val cleanPart = partTitle.trim()
    if (isNestedMultiPart && cleanPart.isNotEmpty() && cleanPart != cleanTitle) {
        return if (cleanTitle.isNotEmpty()) "$cleanTitle · $cleanPart" else cleanPart
    }
    return cleanTitle.ifEmpty { cleanPart.ifEmpty { "第 $episodeNumber 集" } }
}

private fun buildCollectionEntries(
    collection: VideoCollection,
    partsByAid: Map<String, List<VideoItem>>,
): List<GroupVideoEntry> = buildList {
    collection.orderedAids.forEachIndexed { index, epAid ->
        val epParts = partsByAid[epAid] ?: return@forEachIndexed
        val episodeNumber = index + 1
        val isNestedMultiPart = epParts.size > 1
        for (part in epParts) {
            add(
                GroupVideoEntry(
                    video = part,
                    badge = formatCollectionBadge(episodeNumber, part.pageIndex, isNestedMultiPart),
                    displayTitle = formatCollectionEntryTitle(
                        videoTitle = part.title,
                        partTitle = part.partTitle,
                        episodeNumber = episodeNumber,
                        pageIndex = part.pageIndex,
                        isNestedMultiPart = isNestedMultiPart,
                    ),
                    episodeNumber = episodeNumber,
                ),
            )
        }
    }
}

private fun defaultEntriesForParts(parts: List<VideoItem>): List<GroupVideoEntry> =
    parts.map { part ->
        GroupVideoEntry(
            video = part,
            badge = "P${part.pageIndex}",
            displayTitle = part.partTitle.trim(),
        )
    }

private fun entrySearchText(entry: GroupVideoEntry, isCollection: Boolean): String =
    if (isCollection) {
        "${entry.video.title}\n${entry.video.partTitle}\n${entry.displayTitle}"
    } else {
        entry.video.partTitle
    }

internal fun sortVideoGroups(groups: List<VideoGroup>, sort: LibrarySort): List<VideoGroup> = when (sort) {
    LibrarySort.NEWEST_FIRST -> sortByNumber(groups, descending = true, VideoGroup::latestCreateStamp)
    LibrarySort.OLDEST_FIRST -> sortByNumber(groups, descending = false, VideoGroup::earliestCreateStamp)
    LibrarySort.SHORTEST_FIRST -> sortByNumber(groups, descending = false, VideoGroup::totalDurationMs)
    LibrarySort.LONGEST_FIRST -> sortByNumber(groups, descending = true, VideoGroup::totalDurationMs)
    LibrarySort.SMALLEST_FIRST -> sortByNumber(groups, descending = false, VideoGroup::totalSizeBytes)
    LibrarySort.LARGEST_FIRST -> sortByNumber(groups, descending = true, VideoGroup::totalSizeBytes)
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
            parts = group.entries,
            partTitleOf = { entry -> entrySearchText(entry, group.isCollection) },
            query = query,
            isFilterActive = filter.isActive,
            partMatchesFilter = { entry -> filter.matches(entry.video) },
        )
    }
}

/**
 * 将当前首页可见分组展平为播放队列快照：
 * 保留分组顺序与组内分 P / 合集顺序；若开启筛选或仅命中子条目，则只收录匹配的条目。
 */
internal fun flattenPlaybackQueue(
    groups: List<VideoGroup>,
    filter: LibraryFilter,
    query: String,
): List<VideoItem> = flattenGroupParts(
    groups = groups,
    titleOf = VideoGroup::title,
    partsOf = VideoGroup::entries,
    partTitleOf = { entry -> entrySearchText(entry, entry.episodeNumber != null) },
    query = query,
    isFilterActive = filter.isActive,
    partMatchesFilter = { entry -> filter.matches(entry.video) },
).map(GroupVideoEntry::video)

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
    val collection = group.collection
    if (collection != null) {
        return pickDefaultPartFrom(
            parts = group.parts,
            cidOf = { item -> "${item.aid}_${item.cid}" },
            hasSavedProgress = { part -> progressStore.load(part) != null },
            lastPlayedCid = progressStore.lastPlayedInCollection(collection.id),
        )
    }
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

internal fun <T> countDistinctVideoAids(
    items: List<T>,
    aidOf: (T) -> String,
): Int = items.mapTo(HashSet(), aidOf).size

internal fun <T> matchesGroupQueryAndFilter(
    title: String,
    parts: List<T>,
    partTitleOf: (T) -> String,
    query: String,
    isFilterActive: Boolean,
    partMatchesFilter: (T) -> Boolean,
): Boolean {
    val keyword = query.trim()
    val titleMatched = keyword.isEmpty() || title.contains(keyword, ignoreCase = true)
    return parts.any { part ->
        (!isFilterActive || partMatchesFilter(part)) &&
            (titleMatched || partTitleOf(part).contains(keyword, ignoreCase = true))
    }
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

internal const val MIN_COLLECTION_LOCAL_HITS = 2
