package io.candy.tick.ui.common

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.candy.tick.R
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.PullToRefreshState
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/**
 * 刷新头最短驻留：程序化触发（如错误横幅点「重试」）时，Miuix 刷新头从 0dp 展开约需 220ms，
 * 600ms = ~220ms 展开 + ~380ms 稳定旋转（与 rememberMinDwellBusy 体感一致），防秒败一闪而过。
 */
private const val MIN_REFRESHING_SHOWN_MS = 600L

/**
 * 首页和详情共用四态刷新头。Miuix 的 contentPadding 只移动刷新头的绘制位置；
 * 列表与顶栏之间的留白由各页面自己分配。
 */
@Composable
internal fun <T> CandyPullToRefresh(
    requestState: StateFlow<T>,
    refreshing: (T) -> Boolean,
    onRefresh: () -> Unit,
    pullToRefreshState: PullToRefreshState,
    topAppBarScrollBehavior: ScrollBehavior?,
    modifier: Modifier = Modifier,
    topOffset: androidx.compose.ui.unit.Dp = 0.dp,
    observeExternalRefresh: Boolean = true,
    holdRefreshingHeader: Boolean = true,
    active: Boolean = true,
    content: @Composable () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val latestRefreshing by androidx.compose.runtime.rememberUpdatedState(refreshing)
    val latestObserveExternal by androidx.compose.runtime.rememberUpdatedState(observeExternalRefresh)
    val latestHoldHeader by androidx.compose.runtime.rememberUpdatedState(holdRefreshingHeader)
    val latestActive by androidx.compose.runtime.rememberUpdatedState(active)
    // 初始恒为 false：切走再切回页面时若后台仍在刷新，不重播一遍「下拉展开→刷新完成」动画
    var headerRefreshing by remember(requestState) { mutableStateOf(false) }
    // 最短显示：失败/304 来得快时刷新头一闪而过（loading 反馈要匹配等待、避免闪烁）。
    var busySince by remember(requestState) { mutableLongStateOf(0L) }
    // 页面彻底切离可视区，或改为由页内高信息密度进度条接管时，静默复位刷新头
    LaunchedEffect(active, holdRefreshingHeader) {
        if (!active || !holdRefreshingHeader) headerRefreshing = false
    }
    LaunchedEffect(requestState) {
        var armed = !latestRefreshing(requestState.value)
        requestState.collect {
            if (latestRefreshing(it)) {
                if (armed && latestObserveExternal && latestHoldHeader && latestActive && !headerRefreshing) {
                    busySince = android.os.SystemClock.elapsedRealtime()
                    headerRefreshing = true
                }
            } else {
                armed = true
                if (headerRefreshing) {
                    val elapsed = android.os.SystemClock.elapsedRealtime() - busySince
                    if (elapsed < MIN_REFRESHING_SHOWN_MS) delay(MIN_REFRESHING_SHOWN_MS - elapsed)
                    // 保底期间可能又起一轮新刷新：只有确实空闲才收起
                    if (!latestRefreshing(requestState.value)) headerRefreshing = false
                }
            }
        }
    }
    PullToRefresh(
        isRefreshing = headerRefreshing,
        onRefresh = {
            onRefresh()
            // 回读而非强制置 true：onRefresh 可能不产生状态发射（如刷新已在途被合并），
            // 强制置 true 后 collector 无事件收尾 → 刷新头永久转圈；
            // 当 holdRefreshingHeader = false 时仅借下拉手势触发，释放后立即收起交棒给页内进度条。
            if (latestHoldHeader && refreshing(requestState.value)) {
                busySince = android.os.SystemClock.elapsedRealtime()
                headerRefreshing = true
            } else {
                headerRefreshing = false
            }
        },
        pullToRefreshState = pullToRefreshState,
        topAppBarScrollBehavior = topAppBarScrollBehavior,
        contentPadding = PaddingValues(top = topOffset + 6.dp),
        color = scheme.primaryVariant, // 薄荷主色：与全应用活动色统一
        refreshTexts = listOf(
            stringResource(R.string.refresh_pull),
            stringResource(R.string.refresh_release),
            stringResource(R.string.refresh_refreshing),
            stringResource(R.string.refresh_done),
        ),
        modifier = modifier,
    ) {
        content()
    }
}
