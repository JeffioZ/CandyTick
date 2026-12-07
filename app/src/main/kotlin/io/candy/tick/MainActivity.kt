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
        // 开屏退场动效（对齐 DESIGN.md §6.2）：
        // - 真冷启动：200ms 整屏同步平滑淡出 + 图标 1.0→1.04 微呼吸缩放，底色与 L0 同值无缝衔接；
        // - 后台被杀重建（savedInstanceState != null）或系统「动画时长缩放=0」：直接 provider.remove()，零额外延迟；
        // - 安全读取 iconView，兼容部分 OEM 通知/快捷方式空开屏场景避免异常。
        val isRestoredLaunch = savedInstanceState != null
        splashScreen.setOnExitAnimationListener { provider ->
            val motionEnabled = android.provider.Settings.Global.getFloat(
                contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) != 0f
            if (isRestoredLaunch || !motionEnabled) {
                provider.remove()
                return@setOnExitAnimationListener
            }
            val duration = 200L
            val interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            runCatching { provider.iconView }.getOrNull()?.animate()
                ?.scaleX(1.04f)
                ?.scaleY(1.04f)
                ?.setDuration(duration)
                ?.setInterpolator(interpolator)
                ?.start()
            provider.view.animate()
                .alpha(0f)
                .setDuration(duration)
                .setInterpolator(interpolator)
                .withEndAction { provider.remove() }
                .start()
        }
        // 仅真冷启动消费 extra：旋转/后台回收重建会带着原 intent 重走 onCreate，
        // 此时再消费会把用户已离开的通知目标页重新压回栈
        if (savedInstanceState == null) {
            consumeNavIntent(intent)
        } else {
            pendingNavTarget = savedInstanceState.getString(SAVED_NOTIFICATION_TARGET)?.let {
                runCatching { Json.decodeFromString<AppRoute>(it) }.getOrNull()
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
                CandyTickTheme(
                    themeMode = settings.themeMode,
                    dynamicColor = settings.dynamicColor,
                ) {
                    // 全应用统一实底体系（DESIGN.md §1.2）：停用根级 LayerBackdrop 离屏采样，
                    // 确保普通页面与硬件 WebView 页面下的顶栏、弹层与提示胶囊 100% 视觉一致且零闪烁。
                    Box(modifier = Modifier.fillMaxSize()) {
                        Scaffold(
                            containerColor = Color.Transparent,
                            contentWindowInsets = WindowInsets(0),
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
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
                            // 全局更新弹窗：挂在根 Scaffold 内，使用 OverlayBottomSheet 统一 L3 实底浮层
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
