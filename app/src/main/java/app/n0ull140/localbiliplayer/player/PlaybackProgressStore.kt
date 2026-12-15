package app.n0ull140.localbiliplayer.player

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.n0ull140.localbiliplayer.model.VideoItem

internal const val RESUME_START_THRESHOLD_MS = 5_000L
internal const val RESUME_END_THRESHOLD_MS = 5_000L

internal fun progressKey(aid: String, cid: String): String = "${aid}_$cid"

internal fun effectiveDurationMs(playerDurationMs: Long, fallbackDurationMs: Long): Long = when {
    playerDurationMs > 0L -> playerDurationMs
    fallbackDurationMs > 0L -> fallbackDurationMs
    else -> 0L
}

internal fun resolveSavedPositionMs(positionMs: Long, durationMs: Long, ended: Boolean): Long? {
    if (ended) return null
    if (positionMs < RESUME_START_THRESHOLD_MS) return null
    if (durationMs > 0L && durationMs - positionMs < RESUME_END_THRESHOLD_MS) return null
    return positionMs
}

/**
 * 本地跨次续播进度存储，按 `${aid}_${cid}` 写入 App 私有 SharedPreferences。
 * 开头或距结尾不足 5 秒、以及播放结束时自动清理记录。
 */
class PlaybackProgressStore internal constructor(
    private val readRaw: (String) -> Long?,
    private val writeRaw: (String, Long?) -> Unit,
    private val clearRaw: () -> Unit,
    private val countRaw: () -> Int,
    private val readLastCid: (String) -> String? = { null },
    private val writeLastCid: (String, String?) -> Unit = { _, _ -> },
    private val clearLastCids: () -> Unit = {},
) {
    private constructor(
        prefs: SharedPreferences,
        lastPartPrefs: SharedPreferences,
    ) : this(
        readRaw = { key -> if (prefs.contains(key)) prefs.getLong(key, 0L) else null },
        writeRaw = { key, value ->
            prefs.edit {
                if (value == null) remove(key) else putLong(key, value)
            }
        },
        clearRaw = { prefs.edit { clear() } },
        countRaw = { prefs.all.size },
        readLastCid = { aid -> lastPartPrefs.getString(aid, null) },
        writeLastCid = { aid, cid ->
            lastPartPrefs.edit {
                if (cid == null) remove(aid) else putString(aid, cid)
            }
        },
        clearLastCids = { lastPartPrefs.edit { clear() } },
    )

    constructor(context: Context) : this(
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        lastPartPrefs = context.getSharedPreferences(LAST_PART_PREFS_NAME, Context.MODE_PRIVATE),
    )

    fun load(video: VideoItem): Long? = loadByKey(progressKey(video.aid, video.cid), video.durationMs)

    fun lastPlayedCid(aid: String): String? = readLastCid(aid)

    fun lastPlayedInCollection(collectionId: String): String? = readLastCid(collectionLastKey(collectionId))

    fun save(
        video: VideoItem,
        positionMs: Long,
        durationMs: Long,
        ended: Boolean = false,
        collectionId: String? = null,
    ) {
        saveForPart(
            aid = video.aid,
            cid = video.cid,
            positionMs = positionMs,
            durationMs = effectiveDurationMs(durationMs, video.durationMs),
            ended = ended,
            collectionId = collectionId,
        )
    }

    fun clear(video: VideoItem, collectionId: String? = null) {
        clearPart(video.aid, video.cid, collectionId = collectionId)
    }

    fun clearAll() {
        clearRaw()
        clearLastCids()
    }

    fun count(): Int = countRaw()

    internal fun loadByKey(key: String, durationMs: Long): Long? {
        val saved = readRaw(key) ?: return null
        return resolveSavedPositionMs(saved, durationMs, ended = false)
    }

    internal fun saveForPart(
        aid: String,
        cid: String,
        positionMs: Long,
        durationMs: Long,
        ended: Boolean = false,
        collectionId: String? = null,
    ) {
        val resolved = resolveSavedPositionMs(positionMs, durationMs, ended)
        val videoKey = progressKey(aid, cid)
        writeRaw(videoKey, resolved)
        if (resolved != null) {
            writeLastCid(aid, cid)
        } else if (readLastCid(aid) == cid) {
            writeLastCid(aid, null)
        }
        if (collectionId != null) {
            val colKey = collectionLastKey(collectionId)
            if (resolved != null) {
                writeLastCid(colKey, videoKey)
            } else if (readLastCid(colKey) == videoKey) {
                writeLastCid(colKey, null)
            }
        }
    }

    internal fun clearPart(aid: String, cid: String, collectionId: String? = null) {
        val videoKey = progressKey(aid, cid)
        writeRaw(videoKey, null)
        if (readLastCid(aid) == cid) {
            writeLastCid(aid, null)
        }
        if (collectionId != null) {
            val colKey = collectionLastKey(collectionId)
            if (readLastCid(colKey) == videoKey) {
                writeLastCid(colKey, null)
            }
        }
    }

    private fun collectionLastKey(collectionId: String): String = "col_$collectionId"

    private companion object {
        const val PREFS_NAME = "playback_progress"
        const val LAST_PART_PREFS_NAME = "playback_last_part"
    }
}
