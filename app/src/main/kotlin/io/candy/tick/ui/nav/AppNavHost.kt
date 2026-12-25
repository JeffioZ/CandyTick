package io.candy.tick.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.candy.tick.CandyTickApp
import io.candy.tick.data.PROVIDER_GITHUB
import io.candy.tick.ui.add.AddScreen
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.detail.DetailScreen
import io.candy.tick.ui.detail.DetailTarget
import io.candy.tick.ui.inspect.AppDetailScreen
import io.candy.tick.ui.inspect.SnapshotDiffScreen
import io.candy.tick.ui.settings.DiagnosticsSettingsScreen
import io.candy.tick.ui.settings.DownloadSettingsScreen
import io.candy.tick.ui.settings.GitHubAccelSettingsScreen
import io.candy.tick.ui.settings.InspectSettingsScreen
import io.candy.tick.ui.settings.OpenSourceLicensesScreen
import io.candy.tick.ui.settings.SettingsScreen
import io.candy.tick.ui.settings.TabOrderSettingsScreen
import io.candy.tick.ui.store.StoreSettingsScreen
import io.candy.tick.ui.store.StoreUpdatesScreen
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.nav.transition.NavTransitions

@Serializable
sealed interface AppRoute : NavKey

@Serializable
data object RouteHome : AppRoute

@Serializable
data object RouteAdd : AppRoute

@Serializable
data class RouteSettings(
    val focusImport: Boolean = false,
    val focusToken: Boolean = false,
) : AppRoute

@Serializable
data class RouteDetail(
    val repoId: Long,
    val releaseTag: String? = null,
    val releaseRequestId: String? = null,
) : AppRoute

@Serializable
data class RoutePreview(
    val owner: String,
    val repo: String,
    val repoId: Long = -1L,
    val provider: String = PROVIDER_GITHUB,
) : AppRoute

@Serializable
data object RouteStoreUpdates : AppRoute

@Serializable
data object RouteStoreSettings : AppRoute

@Serializable
data object RouteOpenSourceLicenses : AppRoute

@Serializable
data object RouteInspectSettings : AppRoute

@Serializable
data object RouteGitHubAccelSettings : AppRoute

@Serializable
data object RouteDownloadSettings : AppRoute

@Serializable
data object RouteDiagnosticsSettings : AppRoute

@Serializable
data object RouteTabOrderSettings : AppRoute

@Serializable
data class RouteAppDetail(
    val packageName: String,
    val apkUri: String? = null,
) : AppRoute

@Serializable
data class RouteSnapshotDiff(
    val snapshotTimestamp: Long,
    val packageName: String,
) : AppRoute

@Composable
fun AppNavHost(
    pendingTarget: AppRoute? = null,
    onNavConsumed: (AppRoute) -> Unit = {},
    onOpenTokenSettings: () -> Unit = {},
    onOpenImport: () -> Unit = {},
    onOpenTranslationSettings: () -> Unit = {},
) {
    val app = LocalContext.current.applicationContext as CandyTickApp
    // 冷启动：初始栈直达目标（返回语义：目标 → 首页 → 桌面）；显式指定超类型 AppRoute 确保完整 sealed 层级可序列化
    val backStack = rememberNavBackStack<AppRoute>(
        *buildList<AppRoute> {
            add(RouteHome)
            if (pendingTarget != null && pendingTarget != RouteHome) add(pendingTarget)
        }.toTypedArray(),
    )
    androidx.compose.runtime.LaunchedEffect(pendingTarget) {
        val target = pendingTarget ?: return@LaunchedEffect
        val existing = backStack.indexOfLast { key ->
            key == target || (
                target is RouteDetail && (
                    (key is RouteDetail && key.repoId == target.repoId) ||
                        (key is RoutePreview && key.repoId > 0L && key.repoId == target.repoId)
                    )
                )
        }
        if (existing < 0) {
            backStack.add(target)
        } else {
            while (backStack.lastIndex > existing) backStack.removeLastOrNull()
            if (backStack[existing] != target) backStack[existing] = target
        }
        onNavConsumed(target)
    }
    fun openFromHome(key: NavKey) {
        when (backStack.lastOrNull()) {
            RouteHome -> backStack.add(key)
            null -> {
                backStack.add(RouteHome)
                backStack.add(key)
            }
            else -> {
                // 兜底：栈顶异常不是 Home（真机复现过导入订阅后首页点击全部失效、重启才恢复）。
                // 不弹栈直接入栈——转场窗口（260ms）内旧页仍可点，弹栈会误清刚 push 的页面
                //（Add 页已填内容会丢）；卡死态下 push 后目标页正常出现，栈里残留一页可逐层退回。
                // 同 key 去重：转场窗口内的重复点击不得叠出两份同页（返回时首按看似无反应）
                android.util.Log.w("AppNavHost", "openFromHome top=${backStack.lastOrNull()} unexpected, pushing above it")
                if (backStack.lastOrNull() != key) backStack.add(key)
            }
        }
    }
    fun goBackFrom(key: NavKey) {
        if (backStack.size > 1 && backStack.last() == key) backStack.removeLastOrNull()
    }
    fun openOrPopTo(target: AppRoute) {
        val existing = backStack.indexOfLast { it == target }
        if (existing >= 0) {
            while (backStack.lastIndex > existing) backStack.removeLastOrNull()
        } else {
            backStack.add(target)
        }
    }
    var pendingStoreToken by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var pendingStorePackage by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<Pair<Int, String>?>(null)
    }
    fun openStoreForPackage(pkg: String) {
        val homeIdx = backStack.indexOfLast { it == RouteHome }
        if (homeIdx >= 0) {
            while (backStack.lastIndex > homeIdx) backStack.removeLastOrNull()
        } else {
            backStack.add(RouteHome)
        }
        pendingStoreToken += 1
        pendingStorePackage = pendingStoreToken to pkg
    }
    val motionEnabled = rememberMotionEnabled()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val currentRoute = backStack.lastOrNull()
    val lastRoute = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(currentRoute) }
    androidx.compose.runtime.LaunchedEffect(currentRoute) {
        if (currentRoute != lastRoute.value) {
            lastRoute.value = currentRoute
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }
    }
    // 大屏/折叠屏适配：背景全宽；二级页在 OpaquePage 内居中限宽 640dp，
    // 首页由 HomeShellScreen 接管全宽以便 NavigationRail 贴屏左缘、右侧内容区保持 640dp 居中可读行长。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        val pageBg = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.background
        @Composable
        fun OpaquePage(
            constrainWidth: Boolean = true,
            maxWidth: androidx.compose.ui.unit.Dp = io.candy.tick.ui.common.AdaptiveLayout.MaxReadContentWidth,
            content: @Composable () -> Unit,
        ) {
            // 每页自备不透明背景（覆盖式转场前置）：背景画在页与页之间而非最外层，
            // 否则滑入的透明页会把下层页整块透出来；二级页按阅读（640dp）/ 操作（720dp）居中限宽
            Box(
                modifier = Modifier.fillMaxSize().background(pageBg),
                contentAlignment = Alignment.Center,
            ) {
                if (constrainWidth) {
                    Box(Modifier.widthIn(max = maxWidth).fillMaxSize()) { content() }
                } else {
                    content()
                }
            }
        }
        NavDisplay(
            backStack = backStack,
            onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
            transition = if (motionEnabled) NavTransitions.MiuixDefault else NavTransitions.None,
            // 横屏消费两侧 displayCutout 与三键 navigationBars 安全区；640dp 内容列限宽下沉至各页内部，使平板侧栏贴屏左缘
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal),
                ),
        ) {
            entry<RouteHome> {
                OpaquePage(constrainWidth = false) {
                    HomeShellScreen(
                        isTopRoute = backStack.lastOrNull() == RouteHome,
                        onOpenAdd = { openFromHome(RouteAdd) },
                        onOpenDetail = { openFromHome(RouteDetail(it)) },
                        onOpenStoreSettings = { openFromHome(RouteStoreSettings) },
                        onOpenInspectSettings = { openFromHome(RouteInspectSettings) },
                        onOpenGitHubAccelSettings = { openFromHome(RouteGitHubAccelSettings) },
                        onOpenDownloadSettings = { openFromHome(RouteDownloadSettings) },
                        onOpenDiagnosticsSettings = { openFromHome(RouteDiagnosticsSettings) },
                        onOpenTabOrderSettings = { openFromHome(RouteTabOrderSettings) },
                        onOpenLicenses = { openFromHome(RouteOpenSourceLicenses) },
                        onOpenAppDetail = { pkg -> openFromHome(RouteAppDetail(packageName = pkg)) },
                        onOpenSnapshotDiff = { ts, pkg -> openFromHome(RouteSnapshotDiff(ts, pkg)) },
                        onOpenTokenSettings = onOpenTokenSettings,
                        onOpenImport = onOpenImport,
                        pendingStorePackage = pendingStorePackage,
                        onConsumePendingStorePackage = { pendingStorePackage = null },
                    )
                }
            }
            entry<RouteAdd> { k ->
                OpaquePage {
                    AddScreen(
                        onClose = { goBackFrom(k) },
                        onOpenRepo = { info, subscribed ->
                            val next: AppRoute = if (subscribed) {
                                RouteDetail(info.githubId)
                            } else {
                                app.container.repoRepository.putPreviewSeed(info)
                                RoutePreview(owner = info.owner, repo = info.repo, repoId = info.githubId)
                            }
                            if (backStack.lastOrNull() == k) backStack.add(next)
                        },
                        onOpenDirectPreview = { owner, repo ->
                            val next = RoutePreview(owner = owner, repo = repo)
                            if (backStack.lastOrNull() == k) backStack.add(next)
                        },
                        onOpenTokenSettings = onOpenTokenSettings,
                    )
                }
            }
            entry<RouteSettings> { k ->
                OpaquePage {
                    SettingsScreen(
                        onBack = { goBackFrom(k) },
                        autoOpenImport = k.focusImport,
                        autoOpenToken = k.focusToken,
                        onOpenStoreSettings = { openOrPopTo(RouteStoreSettings) },
                        onOpenInspectSettings = { openOrPopTo(RouteInspectSettings) },
                        onOpenGitHubAccelSettings = { openOrPopTo(RouteGitHubAccelSettings) },
                        onOpenDownloadSettings = { openOrPopTo(RouteDownloadSettings) },
                        onOpenDiagnosticsSettings = { openOrPopTo(RouteDiagnosticsSettings) },
                        onOpenTabOrderSettings = { openOrPopTo(RouteTabOrderSettings) },
                        onOpenLicenses = { openOrPopTo(RouteOpenSourceLicenses) },
                    )
                }
            }
            entry<RouteInspectSettings> { k ->
                OpaquePage {
                    InspectSettingsScreen(
                        onBack = { goBackFrom(k) },
                    )
                }
            }
            entry<RouteGitHubAccelSettings> { k ->
                OpaquePage {
                    GitHubAccelSettingsScreen(
                        onBack = { goBackFrom(k) },
                    )
                }
            }
            entry<RouteDownloadSettings> { k ->
                OpaquePage {
                    DownloadSettingsScreen(
                        onBack = { goBackFrom(k) },
                    )
                }
            }
            entry<RouteDiagnosticsSettings> { k ->
                OpaquePage {
                    DiagnosticsSettingsScreen(
                        onBack = { goBackFrom(k) },
                    )
                }
            }
            entry<RouteTabOrderSettings> { k ->
                OpaquePage {
                    TabOrderSettingsScreen(
                        onBack = { goBackFrom(k) },
                    )
                }
            }
            entry<RouteOpenSourceLicenses> { k ->
                OpaquePage {
                    OpenSourceLicensesScreen(
                        onBack = { goBackFrom(k) },
                    )
                }
            }
            entry<RouteAppDetail> { k ->
                OpaquePage(maxWidth = io.candy.tick.ui.common.AdaptiveLayout.MaxOperateContentWidth) {
                    AppDetailScreen(
                        packageName = k.packageName,
                        apkUri = k.apkUri,
                        onBack = { goBackFrom(k) },
                        onOpenAppDetail = { pkg ->
                            if (backStack.lastOrNull() == k && pkg != k.packageName) {
                                backStack.add(RouteAppDetail(packageName = pkg))
                            }
                        },
                        onOpenStoreForPackage = { pkg ->
                            if (backStack.lastOrNull() == k) openStoreForPackage(pkg)
                        },
                        onOpenRepoDetail = { repoId ->
                            if (backStack.lastOrNull() == k) {
                                val existing = backStack.indexOfLast { it is RouteDetail && it.repoId == repoId }
                                if (existing >= 0) {
                                    while (backStack.lastIndex > existing) backStack.removeLastOrNull()
                                } else {
                                    backStack.add(RouteDetail(repoId))
                                }
                            }
                        },
                    )
                }
            }
            entry<RouteSnapshotDiff> { k ->
                OpaquePage(maxWidth = io.candy.tick.ui.common.AdaptiveLayout.MaxOperateContentWidth) {
                    SnapshotDiffScreen(
                        snapshotTimestamp = k.snapshotTimestamp,
                        packageName = k.packageName,
                        onBack = { goBackFrom(k) },
                        onOpenAppDetail = { pkg ->
                            if (backStack.lastOrNull() == k) backStack.add(RouteAppDetail(packageName = pkg))
                        },
                    )
                }
            }
            entry<RouteStoreUpdates> { k ->
                OpaquePage(maxWidth = io.candy.tick.ui.common.AdaptiveLayout.MaxOperateContentWidth) {
                    StoreUpdatesScreen(
                        onBack = { goBackFrom(k) },
                        onOpenStoreSettings = { openOrPopTo(RouteStoreSettings) },
                        onOpenAppDetail = { pkg ->
                            if (backStack.lastOrNull() == k) backStack.add(RouteAppDetail(packageName = pkg))
                        },
                        isTopRoute = backStack.lastOrNull() == k,
                    )
                }
            }
            entry<RouteStoreSettings> { k ->
                OpaquePage {
                    StoreSettingsScreen(
                        onBack = { goBackFrom(k) },
                        onOpenStoreUpdates = { openOrPopTo(RouteStoreUpdates) },
                    )
                }
            }
            // 重复点击同仓通知时只更新请求，保留原有的详情 ViewModel、列表位置与页面转场状态。
            entry<RouteDetail>(contentKey = { "detail:${it.repoId}" }) { k ->
                OpaquePage {
                    DetailScreen(
                        target = DetailTarget.Tracked(k.repoId),
                        onBack = { goBackFrom(k) },
                        onOpenTokenSettings = onOpenTokenSettings,
                        onOpenTranslationSettings = onOpenTranslationSettings,
                        onOpenAppDetail = { pkg ->
                            if (backStack.lastOrNull() == k) backStack.add(RouteAppDetail(packageName = pkg))
                        },
                        onRemoved = {
                            backStack.removeAll {
                                (it is RouteDetail && it.repoId == k.repoId) ||
                                    (it is RoutePreview && it.repoId == k.repoId)
                            }
                        },
                        releaseRequestId = k.releaseRequestId,
                        releaseTag = k.releaseTag,
                    )
                }
            }
            entry<RoutePreview> { k ->
                OpaquePage {
                    DetailScreen(
                        target = DetailTarget.Preview(
                            owner = k.owner,
                            repo = k.repo,
                            repoId = k.repoId.takeIf { it > 0L },
                            provider = k.provider,
                        ),
                        onBack = { goBackFrom(k) },
                        onOpenTokenSettings = onOpenTokenSettings,
                        onOpenTranslationSettings = onOpenTranslationSettings,
                        onOpenAppDetail = { pkg ->
                            if (backStack.lastOrNull() == k) backStack.add(RouteAppDetail(packageName = pkg))
                        },
                        onRemoved = {
                            backStack.removeAll {
                                it == k || (k.repoId > 0L && it is RouteDetail && it.repoId == k.repoId)
                            }
                        },
                    )
                }
            }
        }
    }
}
