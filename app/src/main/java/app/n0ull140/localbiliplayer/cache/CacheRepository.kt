package app.n0ull140.localbiliplayer.cache

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.content.edit
import app.n0ull140.localbiliplayer.model.SubtitleTrack
import app.n0ull140.localbiliplayer.model.VideoChapter
import app.n0ull140.localbiliplayer.model.VideoCollection
import app.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** 缓存扫描结果。 */
sealed interface ScanResult {
    data object NoPermission : ScanResult

    data class Success(
        val videos: List<VideoItem>,
        val elapsedMs: Long,
    ) : ScanResult

    data class Error(
        val message: String,
    ) : ScanResult
}

/** 播放前对缓存条目 index.json 的可读性与 DRM 预检结果。 */
enum class CachePlayability {
    Playable,
    NoPermission,
    FileUnavailable,
    Unreadable,
    DrmProtected,
}

/** 联网查询并落盘合集清单的结果。 */
sealed interface CollectionSyncResult {
    data class Updated(
        val collection: VideoCollection,
        val collections: List<VideoCollection>,
    ) : CollectionSyncResult

    data object NotInCollection : CollectionSyncResult

    data class Failed(val message: String) : CollectionSyncResult
}

/** 联网查询并落盘视频官方章节的结果。 */
sealed interface ChapterSyncResult {
    data class Updated(val chapters: List<VideoChapter>) : ChapterSyncResult

    data object NoChapters : ChapterSyncResult

    data class Failed(val message: String) : ChapterSyncResult
}

/**
 * 缓存仓库：统一管理 SAF 授权状态、扫描快照（[ScanResultStore]）、合集清单（[CollectionStore]）、
 * 章节缓存（[ChapterStore]）、播放前可读性检查与字幕按需加载，让 UI 层只面对单一缓存入口。
 */
class CacheRepository internal constructor(
    private val context: Context,
    private val scanStore: ScanResultStore,
    private val collectionStore: CollectionStore,
    private val fetchCollection: (String) -> CollectionFetchResult,
    private val chapterStore: ChapterStore = ChapterStore(context),
    private val fetchChapters: (String, String) -> ChapterFetchResult = BiliChapterClient::fetchChapters,
) {
    constructor(context: Context) : this(
        context = context,
        scanStore = ScanResultStore(context),
        collectionStore = CollectionStore(context),
        fetchCollection = BiliCollectionClient::fetchCollectionByAid,
        chapterStore = ChapterStore(context),
        fetchChapters = BiliChapterClient::fetchChapters,
    )

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun savedTreeUri(): Uri? = prefs.getString(KEY_TREE_URI, null)?.let(Uri::parse)

    fun saveTreeUri(uri: Uri) {
        prefs.edit { putString(KEY_TREE_URI, uri.toString()) }
    }

    fun clearTreeUri() {
        prefs.edit { remove(KEY_TREE_URI) }
    }

    internal fun hasReadAccess(uri: Uri): Boolean = try {
        context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
    } catch (_: SecurityException) {
        false
    }

    fun loadSavedVideos(uri: Uri): List<VideoItem>? = scanStore.load(uri)

    fun saveVideos(uri: Uri, videos: List<VideoItem>) {
        try {
            scanStore.save(uri, videos)
        } catch (_: IOException) {
            // 快照落盘失败时，内存中的扫描结果仍可用于浏览和播放。
        }
    }

    fun loadCollections(): List<VideoCollection> = collectionStore.load()

    suspend fun integrateCollectionFor(aid: String): CollectionSyncResult = withContext(Dispatchers.IO) {
        when (val result = fetchCollection(aid)) {
            is CollectionFetchResult.Found -> {
                val updated = collectionStore.upsert(result.collection)
                CollectionSyncResult.Updated(result.collection, updated)
            }
            CollectionFetchResult.NotInCollection -> CollectionSyncResult.NotInCollection
            is CollectionFetchResult.Failed -> CollectionSyncResult.Failed(result.message)
        }
    }

    fun removeCollection(collectionId: String): List<VideoCollection> =
        collectionStore.remove(collectionId)

    fun clearCollections(): List<VideoCollection> =
        collectionStore.clearAll()

    suspend fun loadChapters(video: VideoItem): List<VideoChapter> = withContext(Dispatchers.IO) {
        chapterStore.load(video.aid, video.cid)
    }

    suspend fun syncChaptersFor(video: VideoItem): ChapterSyncResult = withContext(Dispatchers.IO) {
        when (val result = fetchChapters(video.aid, video.cid)) {
            is ChapterFetchResult.Found -> {
                val saved = chapterStore.save(video.aid, video.cid, result.chapters)
                ChapterSyncResult.Updated(saved)
            }
            ChapterFetchResult.NoChapters -> {
                chapterStore.remove(video.aid, video.cid)
                ChapterSyncResult.NoChapters
            }
            is ChapterFetchResult.Failed -> ChapterSyncResult.Failed(result.message)
        }
    }

    suspend fun clearChaptersFor(video: VideoItem) = withContext(Dispatchers.IO) {
        chapterStore.remove(video.aid, video.cid)
    }

    suspend fun scan(uri: Uri? = savedTreeUri()): ScanResult = withContext(Dispatchers.IO) {
        if (uri == null) return@withContext ScanResult.NoPermission
        try {
            if (!hasReadAccess(uri)) return@withContext ScanResult.NoPermission

            val start = System.currentTimeMillis()
            val videos = SafCacheSource(context, uri).listVideos()
            ScanResult.Success(videos, System.currentTimeMillis() - start)
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            ScanResult.NoPermission
        } catch (e: Exception) {
            ScanResult.Error(e.message ?: "扫描失败")
        }
    }

    suspend fun checkPlayability(video: VideoItem): CachePlayability = withContext(Dispatchers.IO) {
        val treeUri = savedTreeUri()
        if (treeUri != null && !hasReadAccess(treeUri)) {
            return@withContext CachePlayability.NoPermission
        }
        val resolver = context.contentResolver
        val indexUri = video.indexUri
        evaluatePlayability(
            readIndexText = indexUri?.let { uri ->
                { resolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }
            },
            checkVideoReadable = {
                resolver.openInputStream(video.videoUri)?.use { true } ?: false
            },
            checkAudioReadable = {
                resolver.openInputStream(video.audioUri)?.use { true } ?: false
            },
            hasTreeAccess = { isTreeAccessible(treeUri) },
        )
    }

    private fun isTreeAccessible(treeUri: Uri?): Boolean {
        if (treeUri == null || !hasReadAccess(treeUri)) return false
        return try {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            context.contentResolver.query(
                rootDocUri,
                arrayOf(Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null,
            )?.use { it.moveToFirst() } == true
        } catch (_: SecurityException) {
            false
        } catch (_: IOException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: IllegalStateException) {
            false
        }
    }

    suspend fun loadSubtitles(video: VideoItem): List<SubtitleTrack> = withContext(Dispatchers.IO) {
        val dirUri = video.subtitlesDirUri ?: return@withContext emptyList()
        val resolver = context.contentResolver
        try {
            val parentId = DocumentsContract.getDocumentId(dirUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(dirUri, parentId)
            val files = resolver.query(childrenUri, SUBTITLE_COLUMNS, null, null, null)?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)
                val nameColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)
                val mimeTypeColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE)
                buildList {
                    while (cursor.moveToNext()) {
                        val id = cursor.getString(idColumn) ?: continue
                        val name = cursor.getString(nameColumn) ?: continue
                        val mimeType = cursor.getString(mimeTypeColumn)
                        if (mimeType != Document.MIME_TYPE_DIR && name.endsWith(SUBTITLE_EXT, ignoreCase = true)) {
                            add(id to name)
                        }
                    }
                }
            }.orEmpty().sortedBy { it.second }

            loadSubtitleTracks(files) { docId ->
                val fileUri = DocumentsContract.buildDocumentUriUsingTree(dirUri, docId)
                resolver.openInputStream(fileUri)?.use { it.readBytes().decodeToString() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: IOException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        } catch (_: IllegalStateException) {
            emptyList()
        }
    }

    private companion object {
        val SUBTITLE_COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
        )
        const val SUBTITLE_EXT = ".subtitle"
        const val PREFS_NAME = "cache"
        const val KEY_TREE_URI = "tree_uri"
    }
}

private sealed interface SafReadResult<out T> {
    data class Value<T>(val value: T) : SafReadResult<T>
    data class Failed(val playability: CachePlayability) : SafReadResult<Nothing>
}

private inline fun <T> runSafRead(
    hasTreeAccess: () -> Boolean,
    block: () -> T,
): SafReadResult<T> = try {
    SafReadResult.Value(block())
} catch (_: SecurityException) {
    val result = if (hasTreeAccess()) CachePlayability.FileUnavailable else CachePlayability.NoPermission
    SafReadResult.Failed(result)
} catch (_: IOException) {
    SafReadResult.Failed(CachePlayability.FileUnavailable)
} catch (_: IllegalArgumentException) {
    SafReadResult.Failed(CachePlayability.FileUnavailable)
} catch (_: IllegalStateException) {
    SafReadResult.Failed(CachePlayability.FileUnavailable)
}

internal fun evaluatePlayability(
    readIndexText: (() -> String?)?,
    hasDrm: (String) -> Boolean = EntryJsonParser::hasDrm,
    checkVideoReadable: () -> Boolean = { true },
    checkAudioReadable: () -> Boolean = { true },
    hasTreeAccess: () -> Boolean = { false },
): CachePlayability {
    when (val videoResult = runSafRead(hasTreeAccess, checkVideoReadable)) {
        is SafReadResult.Failed -> return videoResult.playability
        is SafReadResult.Value -> if (!videoResult.value) return CachePlayability.Unreadable
    }
    when (val audioResult = runSafRead(hasTreeAccess, checkAudioReadable)) {
        is SafReadResult.Failed -> return audioResult.playability
        is SafReadResult.Value -> if (!audioResult.value) return CachePlayability.Unreadable
    }
    if (readIndexText == null) return CachePlayability.Playable
    val text = when (val indexResult = runSafRead(hasTreeAccess, readIndexText)) {
        is SafReadResult.Failed -> return indexResult.playability
        is SafReadResult.Value -> indexResult.value
    }
    if (text == null) return CachePlayability.Unreadable
    return if (hasDrm(text)) CachePlayability.DrmProtected else CachePlayability.Playable
}

internal fun loadSubtitleTracks(
    files: List<Pair<String, String>>,
    readText: (docId: String) -> String?,
): List<SubtitleTrack> {
    val tracks = files.mapNotNull { (docId, name) ->
        val text = try {
            readText(docId)
        } catch (_: SecurityException) {
            null
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IllegalStateException) {
            null
        } ?: return@mapNotNull null
        BiliSubtitleParser.parse(name, text)
    }
    return BiliSubtitleParser.sortAndLabelTracks(tracks)
}
