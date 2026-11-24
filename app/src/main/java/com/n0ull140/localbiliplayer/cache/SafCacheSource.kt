package com.n0ull140.localbiliplayer.cache

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * 通过 SAF（DocumentFile）扫描 B站缓存的 download 目录树。
 * 并发处理各 aid 目录；每个条目只读 entry.json（DRM 检查挪到播放阶段）。
 */
class SafCacheSource(
    private val context: Context,
    private val treeUri: Uri,
) {

    suspend fun listVideos(): List<VideoItem> = coroutineScope {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@coroutineScope emptyList()
        root.listFiles()
            .filter { it.isDirectory }
            .map { aidDir -> async(Dispatchers.IO) { parseAid(aidDir) } }
            .awaitAll()
            .flatten()
    }

    private fun parseAid(aidDir: DocumentFile): List<VideoItem> {
        val aid = aidDir.name ?: return emptyList()
        return aidDir.listFiles()
            .filter { it.isDirectory }
            .mapNotNull { cDir -> parseVideo(aid, cDir) }
    }

    private fun parseVideo(aid: String, cDir: DocumentFile): VideoItem? {
        val cid = cDir.name ?: return null
        val cChildren = cDir.listFiles().associateBy { it.name }
        val entryFile = cChildren[ENTRY_JSON] ?: return null
        val meta = EntryJsonParser.parseEntry(readText(entryFile)) ?: return null

        // c_<cid> 下的 qn 目录（subtitles 目录不是）
        val qnDir =
            cChildren.values.firstOrNull { it.isDirectory && it.name != SUBTITLES_DIR }
                ?: return null
        val qnChildren = qnDir.listFiles().associateBy { it.name }

        val videoFile = qnChildren[VIDEO_M4S] ?: return null
        val audioFile = qnChildren[AUDIO_M4S] ?: return null

        return VideoItem(
            aid = aid,
            cid = cid,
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
            videoUri = videoFile.uri,
            audioUri = audioFile.uri,
            indexUri = qnChildren[INDEX_JSON]?.uri,
            coverUri = cChildren[COVER_JPG]?.uri,
        )
    }

    private fun readText(file: DocumentFile): String =
        context.contentResolver
            .openInputStream(file.uri)
            ?.use { it.readBytes().decodeToString() }
            ?: ""

    private companion object {
        const val ENTRY_JSON = "entry.json"
        const val INDEX_JSON = "index.json"
        const val VIDEO_M4S = "video.m4s"
        const val AUDIO_M4S = "audio.m4s"
        const val COVER_JPG = "cover.jpg"
        const val SUBTITLES_DIR = "subtitles"
    }
}
