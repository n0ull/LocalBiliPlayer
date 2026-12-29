package app.n0ull140.localbiliplayer.cache

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.documentfile.provider.DocumentFile
import app.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * 通过 SAF 扫描 B 站缓存目录，每个条目读取 entry.json。
 */
class SafCacheSource(
    private val context: Context,
    private val treeUri: Uri,
) {
    private val resolver = context.contentResolver

    suspend fun listVideos(): List<VideoItem> = coroutineScope {
        val root = DocumentFile.fromTreeUri(context, treeUri)
        check(root != null && root.isDirectory) { "无法读取缓存目录" }
        val rootId = DocumentsContract.getDocumentId(root.uri)
        listChildren(rootId)
            .filter { it.isDirectory }
            .map { aidDir -> async(SCAN_DISPATCHER) { parseAid(aidDir) } }
            .awaitAll()
            .flatten()
    }

    private fun parseAid(aidDir: DirectoryEntry): List<VideoItem> =
        listChildren(aidDir.id)
            .filter { it.isDirectory }
            .mapNotNull { cDir -> parseVideo(aidDir.name, cDir) }

    private fun parseVideo(aid: String, cDir: DirectoryEntry): VideoItem? {
        val cChildren = listChildren(cDir.id).associateBy { it.name }
        val entryFile = cChildren[ENTRY_JSON] ?: return null
        val meta = EntryJsonParser.parseEntry(readText(entryFile)) ?: return null

        // c_<cid> 下的 qn 目录（subtitles 目录不是）
        val subtitlesDir = cChildren[SUBTITLES_DIR]?.takeIf { it.isDirectory }
        val qnDir =
            cChildren.values.firstOrNull { it.isDirectory && it.name != SUBTITLES_DIR }
                ?: return null
        val qnChildren = listChildren(qnDir.id).associateBy { it.name }

        val videoFile = qnChildren[VIDEO_M4S] ?: return null
        val audioFile = qnChildren[AUDIO_M4S] ?: return null

        return VideoItem(
            aid = aid,
            cid = cDir.name,
            title = meta.title,
            ownerName = meta.ownerName,
            durationMs = meta.durationMs,
            qualityLabel = meta.qualityLabel,
            width = meta.width,
            height = meta.height,
            pageIndex = meta.pageIndex,
            timeCreateStamp = meta.timeCreateStamp,
            // DRM 检查挪到播放阶段：扫描时默认所有条目可播
            playable = true,
            videoUri = documentUri(videoFile),
            audioUri = documentUri(audioFile),
            indexUri = qnChildren[INDEX_JSON]?.let(::documentUri),
            coverUri = cChildren[COVER_JPG]?.let(::documentUri),
            subtitlesDirUri = subtitlesDir?.let(::documentUri),
            partTitle = meta.partTitle,
            sizeBytes = videoFile.sizeBytes + audioFile.sizeBytes,
        )
    }

    private fun listChildren(parentId: String): List<DirectoryEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        // 同一游标读取名称和类型，省去 DocumentFile 为每个子项发起的额外查询。
        return resolver.query(childrenUri, CHILD_COLUMNS, null, null, null)?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)
            val nameColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)
            val mimeTypeColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE)
            // 用 getColumnIndex 而非 OrThrow：provider 省略该列时按未知大小处理，不让整次扫描失败。
            val sizeColumn = cursor.getColumnIndex(Document.COLUMN_SIZE)
            buildList {
                while (cursor.moveToNext()) {
                    val id = cursor.getString(idColumn) ?: continue
                    val name = cursor.getString(nameColumn) ?: continue
                    val isDirectory = cursor.getString(mimeTypeColumn) == Document.MIME_TYPE_DIR
                    val hasSize = sizeColumn >= 0 && !cursor.isNull(sizeColumn)
                    val sizeBytes = if (hasSize) cursor.getLong(sizeColumn) else 0L
                    add(DirectoryEntry(id, name, isDirectory, sizeBytes))
                }
            }
        }.orEmpty()
    }

    private fun documentUri(entry: DirectoryEntry): Uri =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.id)

    private fun readText(file: DirectoryEntry): String =
        resolver.openInputStream(documentUri(file))
            ?.use { it.readBytes().decodeToString() }
            ?: ""

    private data class DirectoryEntry(
        val id: String,
        val name: String,
        val isDirectory: Boolean,
        val sizeBytes: Long,
    )

    private companion object {
        // Android 进程默认 Binder 线程池约 15 线程；限制并发度避免数百目录同时打满 64 条 IO 线程、造成 CursorWindow 内存尖峰与 Binder 拥堵。
        const val SCAN_PARALLELISM = 6
        val SCAN_DISPATCHER = Dispatchers.IO.limitedParallelism(SCAN_PARALLELISM)
        val CHILD_COLUMNS =
            arrayOf(
                Document.COLUMN_DOCUMENT_ID,
                Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE,
                Document.COLUMN_SIZE,
            )
        const val ENTRY_JSON = "entry.json"
        const val INDEX_JSON = "index.json"
        const val VIDEO_M4S = "video.m4s"
        const val AUDIO_M4S = "audio.m4s"
        const val COVER_JPG = "cover.jpg"
        const val SUBTITLES_DIR = "subtitles"
    }
}
