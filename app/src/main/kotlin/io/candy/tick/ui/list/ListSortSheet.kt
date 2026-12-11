package io.candy.tick.ui.list

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.candy.tick.R
import io.candy.tick.ui.common.CandySortSheet
import io.candy.tick.ui.common.SortSheetOption

private val sortOptions = listOf(
    SortMode.LAST_PUSH to R.string.sort_last_push,
    SortMode.UPDATABLE to R.string.sort_updatable,
    SortMode.ADDED to R.string.sort_added,
    SortMode.STATUS to R.string.sort_status,
    SortMode.NAME to R.string.sort_name,
)

@Composable
internal fun SortSheet(
    show: Boolean,
    current: SortOrder,
    updatableCount: Int,
    onSelect: (SortMode) -> Unit,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    val options = sortOptions.map { (mode, titleRes) ->
        val ascending = if (current.mode == mode) current.ascending else mode.defaultAscending
        SortSheetOption(
            value = mode,
            title = stringResource(titleRes),
            summary = sortSummary(mode, ascending, updatableCount),
            ascending = ascending,
        )
    }
    CandySortSheet(
        show = show,
        title = stringResource(R.string.sort_title),
        options = options,
        selectedValue = current.mode,
        directionHint = stringResource(R.string.sort_direction_hint),
        onSelect = onSelect,
        onDismiss = onDismiss,
        onDismissFinished = onDismissFinished,
    )
}

@Composable
private fun sortSummary(mode: SortMode, ascending: Boolean, updatableCount: Int): String = when (mode) {
    SortMode.LAST_PUSH -> stringResource(if (ascending) R.string.sort_activity_oldest else R.string.sort_activity_newest)
    SortMode.ADDED -> stringResource(if (ascending) R.string.sort_added_oldest else R.string.sort_added_newest)
    SortMode.STATUS -> stringResource(if (ascending) R.string.sort_status_inactive else R.string.sort_status_active)
    SortMode.NAME -> stringResource(if (ascending) R.string.sort_name_az else R.string.sort_name_za)
    SortMode.UPDATABLE -> if (updatableCount == 0) {
        stringResource(R.string.sort_no_updates)
    } else {
        pluralStringResource(
            if (ascending) R.plurals.sort_updates_last else R.plurals.sort_updates_first,
            updatableCount, updatableCount,
        )
    }
}
