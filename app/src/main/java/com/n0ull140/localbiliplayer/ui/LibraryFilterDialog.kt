package com.n0ull140.localbiliplayer.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.n0ull140.localbiliplayer.R

private enum class FilterField(
    @get:StringRes val label: Int,
) {
    ORIENTATION(R.string.library_filter_orientation),
    QUALITY(R.string.library_filter_quality),
    DURATION(R.string.library_filter_duration),
    OWNER(R.string.library_filter_owner),
}

@Composable
internal fun LibraryFilterDialog(
    filter: LibraryFilter,
    videos: List<VideoListItem>,
    onChange: (LibraryFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    var field by remember { mutableStateOf<FilterField?>(null) }
    val currentField = field
    val all = stringResource(R.string.library_filter_all)

    fun select(next: LibraryFilter) {
        onChange(next)
        field = null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(currentField?.label ?: R.string.library_filter)) },
        text = {
            when (currentField) {
                null -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    val orientation = filter.orientation?.let { stringResource(it.label) } ?: all
                    val duration = filter.duration?.let { stringResource(it.label) } ?: all
                    FilterFieldRow(FilterField.ORIENTATION, orientation) { field = FilterField.ORIENTATION }
                    FilterFieldRow(FilterField.QUALITY, filter.quality ?: all) { field = FilterField.QUALITY }
                    FilterFieldRow(FilterField.DURATION, duration) { field = FilterField.DURATION }
                    FilterFieldRow(FilterField.OWNER, filter.ownerName ?: all) { field = FilterField.OWNER }
                }
                FilterField.ORIENTATION -> FilterChoices(
                    LibraryOrientation.entries,
                    filter.orientation,
                    label = { stringResource(it.label) },
                    onSelect = { select(filter.copy(orientation = it)) },
                )
                FilterField.QUALITY -> {
                    val qualities = remember(videos) {
                        videos.map { it.video.qualityLabel }.filter { it.isNotBlank() }.distinct().sorted()
                    }
                    FilterChoices(qualities, filter.quality, label = { it }) { select(filter.copy(quality = it)) }
                }
                FilterField.DURATION -> FilterChoices(
                    LibraryDuration.entries,
                    filter.duration,
                    label = { stringResource(it.label) },
                    onSelect = { select(filter.copy(duration = it)) },
                )
                FilterField.OWNER -> {
                    val owners = remember(videos) {
                        videos.map { it.video.ownerName }.filter { it.isNotBlank() }.distinct().sorted()
                    }
                    FilterChoices(owners, filter.ownerName, label = { it }) { select(filter.copy(ownerName = it)) }
                }
            }
        },
        dismissButton = {
            if (currentField == null && filter.isActive) {
                TextButton(onClick = { onChange(LibraryFilter.ALL) }) {
                    Text(stringResource(R.string.library_filter_clear))
                }
            }
        },
        confirmButton = {
            if (currentField == null) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.library_filter_done)) }
            } else {
                TextButton(onClick = { field = null }) { Text(stringResource(R.string.library_filter_back)) }
            }
        },
    )
}

@Composable
private fun FilterFieldRow(field: FilterField, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(field.label), color = MaterialTheme.colorScheme.onSurface)
        Text(
            value,
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun <T : Any> FilterChoices(
    values: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onSelect: (T?) -> Unit,
) {
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp).selectableGroup()) {
        item(key = "all", contentType = "option") {
            FilterChoice(stringResource(R.string.library_filter_all), selected == null) { onSelect(null) }
        }
        items(values, key = { "value/$it" }, contentType = { "option" }) { value ->
            FilterChoice(label(value), selected == value) { onSelect(value) }
        }
    }
}

@Composable
private fun FilterChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, color = MaterialTheme.colorScheme.onSurface)
    }
}
