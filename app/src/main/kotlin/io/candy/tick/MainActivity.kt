package io.candy.tick

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Resources
import android.os.Bundle
import android.view.View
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
import androidx.compose.ui.graphics.toArgb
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
import io.candy.tick.ui.nav.RouteAppDetail
import io.candy.tick.ui.nav.RouteDetail
import io.candy.tick.ui.nav.RouteHome
import io.candy.tick.ui.nav.RouteSettings
import io.candy.tick.ui.nav.RouteStoreUpdates
import io.candy.tick.ui.theme.CandyTickTheme
import io.candy.tick.ui.theme.LocalRootBackdrop
import io.candy.tick.ui.theme.captureGlassBackdrop
import io.candy.tick.ui.theme.rememberOptionalGlassBackdrop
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
    private var dismissSplashExit: (() -> Unit)? = null

    override fun onResume() {
        super.onResume()
        (application as CandyTickApp).container.existingStoreDownloads()?.onResume()
    }

    override fun onStop() {
        dismissSplashExit?.invoke()
        super.onStop()
    }

    override fun onDestroy() {
        dismissSplashExit?.invoke()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consumeNavIntent(intent)
    }

    private fun consumeNavIntent(intent: Intent) {
        if (intent.action == Intent.ACTION_VIEW && intent.data != null) {
            val uri = intent.data!!
            val mime = intent.type ?: runCatching { contentResolver.getType(uri) }.getOrNull().orEmpty()
            val path = uri.toString()
            if (mime == "application/vnd.android.package-archive" ||
                path.endsWith(".apk", ignoreCase = true)
            ) {
                pendingNavTarget = RouteAppDetail(packageName = "", apkUri = path)
                return
            }
        }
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
        // - 真冷启动：延后 1 帧避开首帧 Compose + 液态玻璃 Shader 首次编译尖峰，200ms 同步淡出 + 图标 1.0→1.04 微缩放；
        // - 温启动（进程存活）、后台被杀重建（savedInstanceState != null）或系统「动画时长缩放=0」：直接 provider.remove()，零额外延迟；
        // - 安全读取 iconView，并在 onStop/onDestroy 兜底取消动画与移除视图，避免残留或闪烁。
        val shouldAnimateSplashExit = savedInstanceState == null && !coldSplashShown
        coldSplashShown = true
        splashScreen.setOnExitAnimationListener { provider ->
            dismissSplashExit?.invoke()
            val motionEnabled = android.provider.Settings.Global.getFloat(
                contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) != 0f
            if (!shouldAnimateSplashExit || !motionEnabled) {
                provider.remove()
                return@setOnExitAnimationListener
            }
            var removed = false
            var animatorSet: AnimatorSet? = null
            fun removeOnce() {
                if (!removed) {
                    removed = true
                    dismissSplashExit = null
                    provider.remove()
                }
            }
            val startExit = Runnable {
                if (removed || !provider.view.isAttachedToWindow || isFinishing || isDestroyed) {
                    removeOnce()
                    return@Runnable
                }
                val duration = 200L
                val interpolator = android.view.animation.DecelerateInterpolator()
                val animators = buildList<Animator>(3) {
                    add(ObjectAnimator.ofFloat(provider.view, View.ALPHA, 1f, 0f))
                    runCatching { provider.iconView }.getOrNull()?.let { iconView ->
                        add(ObjectAnimator.ofFloat(iconView, View.SCALE_X, 1f, 1.04f))
                        add(ObjectAnimator.ofFloat(iconView, View.SCALE_Y, 1f, 1.04f))
                    }
                }
                animatorSet = AnimatorSet().apply {
                    playTogether(animators)
                    this.duration = duration
                    this.interpolator = interpolator
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) = removeOnce()
                        override fun onAnimationCancel(animation: Animator) = removeOnce()
                    })
                    start()
                }
            }
            dismissSplashExit = {
                provider.view.removeCallbacks(startExit)
                val running = animatorSet
                animatorSet = null
                running?.cancel()
                removeOnce()
            }
            provider.view.postOnAnimation(startExit)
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
        val systemDark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val initialDark = when (initialSettings.themeMode) {
            io.candy.tick.data.model.ThemeMode.LIGHT -> false
            io.candy.tick.data.model.ThemeMode.DARK -> true
            io.candy.tick.data.model.ThemeMode.SYSTEM -> systemDark
        }
        val barStyle = if (initialDark) {
            androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
        window.decorView.setBackgroundColor(
            (if (initialDark) io.candy.tick.ui.theme.DarkBackground else io.candy.tick.ui.theme.LightBackground).toArgb(),
        )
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
                    glassEffect = settings.glassEffect,
                ) {
                    val imageViewerController = androidx.compose.runtime.remember {
                        io.candy.tick.ui.common.MarkdownImageViewerController()
                    }
                    androidx.compose.runtime.CompositionLocalProvider(
                        io.candy.tick.ui.common.LocalMarkdownImageViewer provides imageViewerController,
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Scaffold(
                                containerColor = Color.Transparent,
                                contentWindowInsets = WindowInsets(0),
                            ) {
                            val rootBackdrop = rememberOptionalGlassBackdrop()
                            // 延迟挂载：冷启动零额外 ViewModel/Launcher 开销，首次打开后保持组合以完整承接退场动画
                            var tokenSheetMounted by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                            var showGlobalTokenSheet by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                            var importSheetMounted by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                            var showGlobalImportSheet by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                            var translationSheetMounted by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                            var showGlobalTranslationSheet by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                            val openGlobalToken = {
                                tokenSheetMounted = true
                                showGlobalTokenSheet = true
                            }
                            val openGlobalImport = {
                                importSheetMounted = true
                                showGlobalImportSheet = true
                            }
                            val openGlobalTranslation = {
                                translationSheetMounted = true
                                showGlobalTranslationSheet = true
                            }
                            androidx.compose.runtime.CompositionLocalProvider(
                                LocalRootBackdrop provides rootBackdrop,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .captureGlassBackdrop(rootBackdrop),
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
                                            onOpenTokenSettings = openGlobalToken,
                                            onOpenImport = openGlobalImport,
                                            onOpenTranslationSettings = openGlobalTranslation,
                                        )
                                    }
                                }
                                // 全局更新弹窗：挂在根 Scaffold 内，支持液态玻璃/实底统一浮层
                                io.candy.tick.ui.common.UpdateSheet(
                                    selfUpdater = container.selfUpdater,
                                    onOpenTokenSettings = openGlobalToken,
                                )
                                // 全局 Token 配置浮层：原地弹出不跳转设置页，配完留在当前上下文
                                if (tokenSheetMounted) {
                                    io.candy.tick.ui.settings.GlobalTokenSheet(
                                        show = showGlobalTokenSheet,
                                        onDismiss = { showGlobalTokenSheet = false },
                                    )
                                }
                                // 全局导入订阅浮层：首页空态原地弹出，导入后直接呈现仓库列表
                                if (importSheetMounted) {
                                    io.candy.tick.ui.settings.GlobalImportSheet(
                                        show = showGlobalImportSheet,
                                        onDismiss = { showGlobalImportSheet = false },
                                    )
                                }
                                // 全局翻译配置浮层：详情页「更多」原地弹出，配完直接解锁顶栏翻译按钮
                                if (translationSheetMounted) {
                                    io.candy.tick.ui.settings.GlobalTranslationSheet(
                                        show = showGlobalTranslationSheet,
                                        onDismiss = { showGlobalTranslationSheet = false },
                                    )
                                }
                            }
                        }
                            // 全屏 Markdown 图片查看器：位于根 Scaffold 之上（可覆盖 UpdateSheet），位于 FeedbackHost 之下（保存/复制胶囊可见）
                            io.candy.tick.ui.common.MarkdownImageViewerOverlay(imageViewerController)
                            // 位于根 Scaffold 之上：浮层打开期间弹出的提示胶囊不被遮罩压住
                            io.candy.tick.ui.common.FeedbackHost()
                        }
                    }
                }
            }
        }
    }

    private companion object {
        var coldSplashShown = false
    }
}
