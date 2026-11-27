package app.n0ull140.localbiliplayer.ui

import androidx.annotation.StringRes
import app.n0ull140.localbiliplayer.R
import app.n0ull140.localbiliplayer.model.VideoItem

private const val MINUTE_MS = 60_000L

internal enum class LibraryOrientation(
    @get:StringRes val label: Int,
    private val portrait: Boolean,
) {
    LANDSCAPE(R.string.library_filter_landscape, false),
    PORTRAIT(R.string.library_filter_portrait, true),
    ;

    fun matches(video: VideoItem): Boolean {
        val hasSize = video.width > 0 && video.height > 0
        return hasSize && (video.isPortrait == portrait)
    }
}

internal enum class LibraryDuration(
    @get:StringRes val label: Int,
    private val range: LongRange,
) {
    UNDER_FIVE(R.string.library_filter_duration_short, 1L until 5 * MINUTE_MS),
    FIVE_TO_TWENTY(R.string.library_filter_duration_medium, 5 * MINUTE_MS until 20 * MINUTE_MS),
    TWENTY_OR_MORE(R.string.library_filter_duration_long, 20 * MINUTE_MS..Long.MAX_VALUE),
    ;

    fun matches(durationMs: Long): Boolean = durationMs in range
}

internal data class LibraryFilter(
    val orientation: LibraryOrientation? = null,
    val quality: String? = null,
    val duration: LibraryDuration? = null,
    val ownerName: String? = null,
) {
    val isActive: Boolean get() = this != ALL

    fun matches(video: VideoItem): Boolean {
        val matchesOrientation = orientation?.matches(video) ?: true
        val matchesQuality = quality == null || quality == video.qualityLabel
        val matchesDuration = duration?.matches(video.durationMs) ?: true
        val matchesOwner = ownerName == null || ownerName == video.ownerName
        return matchesOrientation && matchesQuality && matchesDuration && matchesOwner
    }

    companion object {
        val ALL = LibraryFilter()
    }
}
