package io.candy.tick

import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Resources
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.candy.tick.data.Notifications
import io.candy.tick.ui.common.StorageStatusHost
import io.candy.tick.ui.nav.AppNavHost
import io.candy.tick.ui.nav.AppRoute
import io.candy.tick.ui.nav.RouteDetail
import io.candy.tick.ui.nav.RouteHome
import io.candy.tick.ui.nav.RouteSettings
import io.candy.tick.ui.nav.RouteStoreUpdates
import io.candy.tick.ui.theme.CandyTickTheme
import io.candy.tick.util.forAppLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.UUID

private const val SAVED_NOTIFICATION_TARGET = "pending_notification_target"

class MainActivity : ComponentActivity() {

    private var pendingNavTarget by mutableStateOf<AppRoute?>(null)

    override fun onResume() {
        super.onResume()
        (application as CandyTickApp).container.existingStoreDownloads()?.onResume()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consumeNavIntent(intent)
    }

    private fun consumeNavIntent(intent: Intent) {
        val repoId = intent.getLongExtra(Notifications.EXTRA_NAV_REPO, -1L)
        pendingNavTarget = when {
            repoId != -1L -> RouteDetail(
                repoId = repoId,
                releaseTag = intent.getStringExtra(Notifications.EXTRA_NAV_RELEASE_TAG)?.takeIf { it.isNotBlank() },
                releaseRequestId = UUID.randomUUID().toString(),
            )
            intent.getBooleanExtra(Notifications.EXTRA_NAV_STORE_UPDATES, false) -> RouteStoreUpdates
            intent.getBooleanExtra(Notifications.EXTRA_NAV_SETTINGS, false) -> RouteSettings()
            intent.action == Notifications.ACTION_NAV_HOME -> RouteHome
            else -> return
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingNavTarget?.let { outState.putString(SAVED_NOTIFICATION_TARGET, Json.encodeToString<AppRoute>(it)) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        // 开屏退场谢幕（2026-11-21）：App 就绪后系统默认硬切收走开屏——冷启动快时
        // 图标一闪而过（开屏语义是「遮加载」，显示时长=启动耗时）。这里接管退场：
        // 图标 1.35× 放大（涟漪散开，「ping 有回应」的谢幕）+ 整屏 300ms 淡出。
        // 浅色态底色=页面底，整屏淡出不可见、只剩图标谢幕；深色态 102B1F→0D100E
        // 交叉淡化替代硬切。不拖慢启动就绪，只把可交互顺延 ~300ms（无感级）；
        // 系统「动画时长缩放=0」时 animator 立即完成 → remove() 即时，自动退化。
        // 10/11 走 core-splashscreen compat，同一 API 生效。
        splashScreen.setOnExitAnimationListener { provider ->
            val duration = 300L // 动效体系 300 档（进度平滑/导航同级）
            val interpolator = android.view.animation.DecelerateInterpolator()
            provider.iconView.animate()
                .scaleX(1.35f)
                .scaleY(1.35f)
                .setDuration(duration)
                .setInterpolator(interpolator)
                .start()
            provider.view.animate()
                .alpha(0f)
                .setDuration(duration)
                .setInterpolator(interpolator)
                .withEndAction { provider.remove() } // 必须remove，否则开屏永驻
                .start()
        }
        // 仅真冷启动消费 extra：旋转/后台回收重建会带着原 intent 重走 onCreate，
        // 此时再消费会把用户已离开的通知目标页重新压回栈
        if (savedInstanceState == null) {
            consumeNavIntent(intent)
        } else {
            pendingNavTarget = savedInstanceState.getString(SAVED_NOTIFICATION_TARGET)?.let {
                Json.decodeFromString<AppRoute>(it)
            }
        }
        val container = (application as CandyTickApp).container
        val initialSettings = container.appStateStore.state.value.settings
        enableEdgeToEdge()
        val settingsFlow = container.appStateStore.state.map { it.settings }.distinctUntilChanged()
        setContent {
            val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = initialSettings)
            // 语言切换（不 recreate）：ContextWrapper 包住 Activity，只覆写 getResources()
            // 的 locale——ViewModel（LocalViewModelStoreOwner）、startActivity、Window 等
            // 全部委托原 Activity，stringResource 走 wrapper.resources 拿新 locale 的串
            val activity = this
            val baseConfiguration = LocalConfiguration.current
            val localizedContext = androidx.compose.runtime.remember(settings.language, baseConfiguration) {
                val localizedRes = activity.forAppLanguage(settings.language).resources
                LocaleList.setDefault(localizedRes.configuration.locales)
                object : ContextWrapper(activity) {
                    override fun getResources(): Resources = localizedRes
                }
            }
            val locales = localizedContext.resources.configuration.locales
            LaunchedEffect(locales) {
                withContext(Dispatchers.IO) { Notifications.ensureChannels(localizedContext) }
            }
            androidx.compose.runtime.CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration,
                LocalResources provides localizedContext.resources,
            ) {
                CandyTickTheme(themeMode = settings.themeMode) {
                    val bgColor = MiuixTheme.colorScheme.background
                    val backdrop = if (isRuntimeShaderSupported()) {
                        rememberLayerBackdrop(backgroundColor = bgColor)
                    } else null
                    val backdropController = androidx.compose.runtime.remember {
                        io.candy.tick.ui.common.AppBackdropController()
                    }
                    val activeBackdrop = backdrop?.takeIf { !backdropController.suppressed }
                    // 根 Scaffold + LayerBackdrop：全 App CandySheet 通过 GlassBottomSheet(renderInRootScaffold = true)
                    // 统一在 API 33+ 获得实时液态玻璃采样；API 29-32 或页面挂载硬件 WebView 期间自动降级为不透明表面防闪烁
                    androidx.compose.runtime.CompositionLocalProvider(
                        io.candy.tick.ui.common.LocalAppBackdrop provides activeBackdrop,
                        io.candy.tick.ui.common.LocalAppBackdropController provides backdropController,
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Scaffold(
                                containerColor = Color.Transparent,
                                contentWindowInsets = WindowInsets(0),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(if (activeBackdrop != null) Modifier.layerBackdrop(activeBackdrop) else Modifier),
                                ) {
                                    StorageStatusHost(container.appStateStore) {
                                        val requested = pendingNavTarget
                                        val target = if (requested is RouteDetail) {
                                            val loaded by container.appStateStore.state.collectAsStateWithLifecycle()
                                            if (loaded.repos.any { it.id == requested.repoId }) requested else RouteHome
                                        } else requested
                                        AppNavHost(
                                            pendingTarget = target,
                                            onNavConsumed = { if (pendingNavTarget == requested && it == target) pendingNavTarget = null },
                                        )
                                    }
                                }
                                // 全局更新弹窗：挂在根 Scaffold 内，支持 GlassBottomSheet 液态玻璃采样
                                io.candy.tick.ui.common.UpdateSheet(container.selfUpdater)
                            }
                            // 位于根 Scaffold 之上：浮层打开期间弹出的提示胶囊不被遮罩压住
                            io.candy.tick.ui.common.FeedbackHost()
                        }
                    }
                }
            }
        }
    }
}
