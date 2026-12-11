package io.candy.tick.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.TextFieldDefaults

internal const val PICKER_SEARCH_THRESHOLD = 15

/** On short windows the search field scrolls with the results, leaving room for the keyboard. */
@Composable
internal fun PickerList(
    state: LazyListState,
    searchable: Boolean,
    query: String,
    label: String,
    onQueryChange: (String) -> Unit,
    content: LazyListScope.() -> Unit,
) {
    DismissKeyboardOnDrag(state.interactionSource, enabled = searchable)
    val scrollSearch = LocalWindowInfo.current.containerDpSize.height < 480.dp
    val searchField: @Composable () -> Unit = {
        PickerSearchField(query, label, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
            onQueryChange(it)
            state.requestScrollToItem(0)
        }
    }
    Column {
        if (searchable && !scrollSearch) searchField()
        LazyColumn(
            state = state,
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier
                .weight(1f, fill = false)
                .candyScrollBar(
                    state = state,
                    trackPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
                ),
        ) {
            if (searchable && scrollSearch) item(key = "__picker_search__") { searchField() }
            content()
        }
    }
}

@Composable
internal fun PickerSearchField(
    query: String,
    label: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onQueryChange: (String) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    CandyTextField(
        value = query,
        onValueChange = { if (it != query) onQueryChange(it) },
        maxLength = InputLimits.SEARCH,
        label = label,
        singleLine = true,
        insideMargin = if (compact) DpSize(14.dp, 10.dp) else TextFieldDefaults.InsideMargin,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
        trailingIcon = if (query.isEmpty()) null else {
            { TextFieldActionButton(onClick = clearTextFieldAction(focus) { onQueryChange("") }) }
        },
        modifier = modifier.fillMaxWidth().focusRequester(focus),
    )
}
