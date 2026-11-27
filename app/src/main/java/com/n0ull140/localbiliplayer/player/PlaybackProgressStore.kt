package com.n0ull140.localbiliplayer.player

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.n0ull140.localbiliplayer.model.VideoItem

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
) {
    private constructor(prefs: SharedPreferences) : this(
        readRaw = { key -> if (prefs.contains(key)) prefs.getLong(key, 0L) else null },
        writeRaw = { key, value ->
            prefs.edit {
                if (value == null) remove(key) else putLong(key, value)
            }
        },
        clearRaw = { prefs.edit { clear() } },
        countRaw = { prefs.all.size },
    )

    constructor(context: Context) : this(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    fun load(video: VideoItem): Long? = loadByKey(progressKey(video.aid, video.cid), video.durationMs)

    fun save(video: VideoItem, positionMs: Long, durationMs: Long, ended: Boolean = false) {
        saveByKey(
            key = progressKey(video.aid, video.cid),
            positionMs = positionMs,
            durationMs = effectiveDurationMs(durationMs, video.durationMs),
            ended = ended,
        )
    }

    fun clear(video: VideoItem) {
        writeRaw(progressKey(video.aid, video.cid), null)
    }

    fun clearAll() {
        clearRaw()
    }

    fun count(): Int = countRaw()

    internal fun loadByKey(key: String, durationMs: Long): Long? {
        val saved = readRaw(key) ?: return null
        return resolveSavedPositionMs(saved, durationMs, ended = false)
    }

    internal fun saveByKey(key: String, positionMs: Long, durationMs: Long, ended: Boolean = false) {
        writeRaw(key, resolveSavedPositionMs(positionMs, durationMs, ended))
    }

    private companion object {
        const val PREFS_NAME = "playback_progress"
    }
}
