package io.candy.tick.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.candy.tick.data.SelfUpdater
import io.candy.tick.ui.common.UpdateSheet
import io.candy.tick.ui.settings.GlobalImportSheet
import io.candy.tick.ui.settings.GlobalTokenSheet
import io.candy.tick.ui.settings.GlobalTranslationSheet

/**
 * 全局浮层状态控制器（从 MainActivity 抽离）：
 * 延迟挂载以保证冷启动零额外 ViewModel/Launcher 开销，首次打开后保持组合以完整承接退场动画。
 */
@Stable
class GlobalOverlayState {
    var tokenSheetMounted by mutableStateOf(false)
    var showTokenSheet by mutableStateOf(false)
    var importSheetMounted by mutableStateOf(false)
    var showImportSheet by mutableStateOf(false)
    var translationSheetMounted by mutableStateOf(false)
    var showTranslationSheet by mutableStateOf(false)

    fun openToken() {
        tokenSheetMounted = true
        showTokenSheet = true
    }

    fun openImport() {
        importSheetMounted = true
        showImportSheet = true
    }

    fun openTranslation() {
        translationSheetMounted = true
        showTranslationSheet = true
    }
}

@Composable
fun rememberGlobalOverlayState(): GlobalOverlayState {
    val state = remember { GlobalOverlayState() }
    var savedTokenMounted by rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(state.tokenSheetMounted) {
        if (state.tokenSheetMounted) savedTokenMounted = true
    }
    if (savedTokenMounted && !state.tokenSheetMounted) {
        androidx.compose.runtime.LaunchedEffect(Unit) {
            state.tokenSheetMounted = true
        }
    }
    return state
}

@Composable
fun GlobalOverlayHost(
    state: GlobalOverlayState,
    selfUpdater: SelfUpdater,
) {
    UpdateSheet(
        selfUpdater = selfUpdater,
        onOpenTokenSettings = state::openToken,
    )
    if (state.tokenSheetMounted) {
        GlobalTokenSheet(
            show = state.showTokenSheet,
            onDismiss = { state.showTokenSheet = false },
        )
    }
    if (state.importSheetMounted) {
        GlobalImportSheet(
            show = state.showImportSheet,
            onDismiss = { state.showImportSheet = false },
        )
    }
    if (state.translationSheetMounted) {
        GlobalTranslationSheet(
            show = state.showTranslationSheet,
            onDismiss = { state.showTranslationSheet = false },
        )
    }
}
