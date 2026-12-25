package io.candy.tick.ui.nav

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import io.candy.tick.data.SourceError
import io.candy.tick.data.model.ThemeMode
import io.candy.tick.ui.common.AdaptiveLayout
import io.candy.tick.ui.common.CandyConfirmButton
import io.candy.tick.ui.common.CandyConfirmDialog
import io.candy.tick.ui.common.CandyDialog
import io.candy.tick.ui.common.CandySortSheet
import io.candy.tick.ui.common.ErrorBanner
import io.candy.tick.ui.common.SortSheetOption
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.theme.CandyTickTheme
import io.candy.tick.ui.theme.LocalRootBackdrop
import io.candy.tick.ui.theme.captureGlassBackdrop
import io.candy.tick.ui.theme.rememberOptionalGlassBackdrop
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole

/**
 * 多形态屏幕自动化布局校准测试（Robolectric + Jetpack Compose UI Test）：
 * 无需实体大屏/折叠屏设备，在 JVM 上真实运行 Compose 布局树并校验几何边界：
 * - 手机竖屏（360×780 / 411×915）：确保底栏与全宽内容零回退；
 * - 手机横屏（740×360 / 851×393）：确保侧栏、弹层与错误横幅在矮视口下不溢出、不重叠；
 * - 折叠屏（673×841 / 841×673）、分屏（600×800 / 600×420）、平板（800×1280 / 1280×800）：
 *   确保侧栏与主内容列零重叠、内容宽保持在可读范围 [320dp, 640dp]、浮层居中限宽且不超视口。
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34])
class MultiScreenLayoutCalibrationTest(
    private val formFactorName: String,
    private val widthDp: Int,
    private val heightDp: Int,
    private val fontScale: Float,
) {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun applyDeviceQualifiers() {
        val orientation = if (widthDp > heightDp) "land" else "port"
        val qualifier = "w${widthDp}dp-h${heightDp}dp-$orientation-xxhdpi"
        RuntimeEnvironment.setQualifiers(qualifier)
        RuntimeEnvironment.setFontScale(fontScale)
    }

    private fun expectRail(): Boolean = AdaptiveLayout.shouldUseNavigationRail(widthDp.dp)

    @Test
    fun homeShellLayoutGeometryIsValidAndNonOverlapping() {
        composeRule.setContent {
            CandyTickTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
                glassEffect = false,
            ) {
                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0),
                ) {
                    HomeShellScreen(
                        isTopRoute = true,
                        onOpenAdd = {},
                        onOpenDetail = {},
                        onOpenStoreSettings = {},
                        onOpenLicenses = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val rootBounds = composeRule.onNodeWithTag("home_shell_root").getUnclippedBoundsInRoot()
        val contentBounds = composeRule.onNodeWithTag("home_content_container").getUnclippedBoundsInRoot()

        assertTrue(
            "[$formFactorName] root width (${rootBounds.width}) should match viewport (${widthDp}dp)",
            rootBounds.width >= (widthDp - 4).dp,
        )
        assertTrue(
            "[$formFactorName] content width (${contentBounds.width}) must never be squashed (< 320dp)",
            contentBounds.width >= 320.dp,
        )
        assertTrue(
            "[$formFactorName] content height (${contentBounds.height}) must stay positive",
            contentBounds.height >= (heightDp - 40).dp,
        )

        if (expectRail()) {
            val railNode = composeRule.onNodeWithTag("home_nav_rail")
            railNode.assertIsDisplayed()
            val railBounds = railNode.getUnclippedBoundsInRoot()
            composeRule.onNodeWithTag("home_nav_bottom").assertDoesNotExist()

            assertTrue(
                "[$formFactorName] rail width (${railBounds.width}) must be positive",
                railBounds.width >= 60.dp,
            )
            assertTrue(
                "[$formFactorName] rail right (${railBounds.right}) must not overlap content left (${contentBounds.left})",
                railBounds.right <= contentBounds.left + 1.dp,
            )
            assertTrue(
                "[$formFactorName] wide-screen content width (${contentBounds.width}) must respect MaxOperateContentWidth (720dp)",
                contentBounds.width <= AdaptiveLayout.MaxOperateContentWidth + 1.dp,
            )
            assertTrue(
                "[$formFactorName] content right (${contentBounds.right}) must stay inside viewport (${widthDp}dp)",
                contentBounds.right <= widthDp.dp + 1.dp,
            )
        } else {
            val bottomNavNode = composeRule.onNodeWithTag("home_nav_bottom")
            bottomNavNode.assertIsDisplayed()
            val bottomBounds = bottomNavNode.getUnclippedBoundsInRoot()
            composeRule.onNodeWithTag("home_nav_rail").assertDoesNotExist()

            // Portrait regression guard: content fills full screen width from 0dp to screenWidth
            assertTrue(
                "[$formFactorName] portrait content left (${contentBounds.left}) must start at 0dp",
                contentBounds.left <= 1.dp,
            )
            assertTrue(
                "[$formFactorName] portrait content width (${contentBounds.width}) must fill viewport (${widthDp}dp)",
                contentBounds.width >= (widthDp - 2).dp,
            )
            assertTrue(
                "[$formFactorName] bottom nav height (${bottomBounds.height}) must be reasonable",
                bottomBounds.height in 48.dp..112.dp,
            )
            assertTrue(
                "[$formFactorName] bottom nav bottom (${bottomBounds.bottom}) must stay within viewport (${heightDp}dp)",
                bottomBounds.bottom <= heightDp.dp + 2.dp,
            )
        }
    }

    @Test
    fun candySortSheetAndAdaptiveSheetBodyFitInsideViewport() {
        val options = List(6) { idx ->
            SortSheetOption(
                value = idx,
                title = "Sort Option $idx",
                summary = "Description for sort option $idx on $formFactorName",
                ascending = idx % 2 == 0,
            )
        }
        composeRule.setContent {
            CandyTickTheme(
                themeMode = ThemeMode.DARK,
                dynamicColor = false,
                glassEffect = false,
            ) {
                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0),
                ) {
                    CandySortSheet(
                        show = true,
                        title = "排序方式",
                        options = options,
                        selectedValue = 0,
                        directionHint = "再次点击当前项切换升降序",
                        onSelect = {},
                        onDismiss = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val sheetBody = composeRule.onNodeWithTag("candy_sheet_body")
        sheetBody.assertIsDisplayed()
        val bodyBounds = sheetBody.getUnclippedBoundsInRoot()

        assertTrue(
            "[$formFactorName] sheet body width (${bodyBounds.width}) must respect MaxContentWidth (640dp)",
            bodyBounds.width <= AdaptiveLayout.MaxContentWidth + 1.dp,
        )
        assertTrue(
            "[$formFactorName] sheet body width (${bodyBounds.width}) must be usable (>= 300dp)",
            bodyBounds.width >= 300.dp,
        )
        assertTrue(
            "[$formFactorName] sheet body top (${bodyBounds.top}) must not clip above viewport",
            bodyBounds.top >= 0.dp,
        )
        assertTrue(
            "[$formFactorName] sheet body bottom (${bodyBounds.bottom}) must stay inside viewport (${heightDp}dp)",
            bodyBounds.bottom <= heightDp.dp + 2.dp,
        )
    }

    @Test
    fun adaptiveSheetViewportDialogFitsOnShortLandscapeAndWideScreens() {
        composeRule.setContent {
            CandyTickTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
                glassEffect = false,
            ) {
                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0),
                ) {
                    CandyDialog(
                        show = true,
                        title = "原生库详情",
                        onDismissRequest = {},
                    ) {
                        val windowHeight: Dp = LocalWindowInfo.current.containerDpSize.height
                        val viewportHeight = AdaptiveLayout.sheetViewportHeight(
                            windowHeight = windowHeight,
                            fraction = 0.56f,
                            minHeight = 360.dp,
                            maxHeight = 480.dp,
                            maxViewportFraction = 0.56f,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(viewportHeight)
                                .testTag("adaptive_sheet_viewport"),
                        ) {
                            Text("ELF Details")
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val bodyBounds = composeRule.onNodeWithTag("candy_sheet_body").getUnclippedBoundsInRoot()
        val viewportBounds = composeRule.onNodeWithTag("adaptive_sheet_viewport").getUnclippedBoundsInRoot()

        assertTrue(
            "[$formFactorName] adaptive sheet top (${bodyBounds.top}) must stay >= 0dp",
            bodyBounds.top >= 0.dp,
        )
        assertTrue(
            "[$formFactorName] adaptive sheet bottom (${bodyBounds.bottom}) must fit inside viewport (${heightDp}dp)",
            bodyBounds.bottom <= heightDp.dp + 2.dp,
        )
        assertTrue(
            "[$formFactorName] adaptive viewport height (${viewportBounds.height}) must stay >= 120dp",
            viewportBounds.height >= 120.dp,
        )
    }

    @Test
    fun errorBannerAndStatusPageRenderWithinViewportBounds() {
        composeRule.setContent {
            CandyTickTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
                glassEffect = false,
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    ErrorBanner(
                        error = SourceError.RateLimited(retryAt = null),
                        hasSavedDetails = true,
                        onRetry = {},
                        onDismiss = {},
                        onConfigureToken = {},
                        modifier = Modifier.testTag("error_banner_probe"),
                    )
                    StatusPage(
                        title = "暂无订阅仓库",
                        subtitle = "点击右上角添加按钮开始关注开源项目更新",
                        actionLabel = "添加仓库",
                        onAction = {},
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("status_page_probe"),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val bannerBounds = composeRule.onNodeWithTag("error_banner_probe").getUnclippedBoundsInRoot()
        val statusBounds = composeRule.onNodeWithTag("status_page_probe").getUnclippedBoundsInRoot()

        assertTrue(
            "[$formFactorName] error banner right (${bannerBounds.right}) must not overflow viewport (${widthDp}dp)",
            bannerBounds.right <= widthDp.dp + 1.dp,
        )
        assertTrue(
            "[$formFactorName] status page bottom (${statusBounds.bottom}) must stay inside viewport (${heightDp}dp)",
            statusBounds.bottom <= heightDp.dp + 1.dp,
        )
    }

    @Test
    fun glassModeHomeShellAndRailInsetStayValidWithoutSquash() {
        composeRule.setContent {
            CandyTickTheme(
                themeMode = ThemeMode.DARK,
                dynamicColor = false,
                glassEffect = true,
            ) {
                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0),
                ) {
                    val rootBackdrop = rememberOptionalGlassBackdrop()
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalRootBackdrop provides rootBackdrop,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .captureGlassBackdrop(rootBackdrop),
                        ) {
                            HomeShellScreen(
                                isTopRoute = true,
                                onOpenAdd = {},
                                onOpenDetail = {},
                                onOpenStoreSettings = {},
                                onOpenLicenses = {},
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val contentBounds = composeRule.onNodeWithTag("home_content_container").getUnclippedBoundsInRoot()
        assertTrue(
            "[$formFactorName][glass] content width (${contentBounds.width}) must never be squashed (< 320dp)",
            contentBounds.width >= 320.dp,
        )
        assertTrue(
            "[$formFactorName][glass] content height (${contentBounds.height}) must stay positive",
            contentBounds.height >= (heightDp - 40).dp,
        )
        if (expectRail()) {
            composeRule.onNodeWithTag("home_nav_rail").assertIsDisplayed()
            composeRule.onNodeWithTag("home_nav_bottom").assertDoesNotExist()
            assertTrue(
                "[$formFactorName][glass] wide-screen content width (${contentBounds.width}) must respect MaxOperateContentWidth (720dp)",
                contentBounds.width <= AdaptiveLayout.MaxOperateContentWidth + 1.dp,
            )
            assertTrue(
                "[$formFactorName][glass] content left (${contentBounds.left}) must leave room for left rail (>= 168dp)",
                contentBounds.left >= 168.dp,
            )
            assertTrue(
                "[$formFactorName][glass] content right (${contentBounds.right}) must stay inside viewport (${widthDp}dp)",
                contentBounds.right <= widthDp.dp + 1.dp,
            )
        } else {
            composeRule.onNodeWithTag("home_nav_bottom").assertIsDisplayed()
            composeRule.onNodeWithTag("home_nav_rail").assertDoesNotExist()
            assertTrue(
                "[$formFactorName][glass] portrait content width (${contentBounds.width}) must fill viewport (${widthDp}dp)",
                contentBounds.width >= (widthDp - 2).dp,
            )
        }
    }

    @Test
    fun confirmDialogFitsCleanlyInsideViewport() {
        composeRule.setContent {
            CandyTickTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
                glassEffect = false,
            ) {
                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0),
                ) {
                    CandyConfirmDialog(
                        show = true,
                        title = "移除此订阅仓库？",
                        summary = "仅会从本地列表中移除，不会影响上游仓库或已安装的应用。",
                        onDismissRequest = {},
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("confirm_dialog_actions"),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CandyConfirmButton(
                                text = "取消",
                                onClick = {},
                                modifier = Modifier.weight(1f),
                            )
                            CandyConfirmButton(
                                text = "移除",
                                onClick = {},
                                role = GlassDialogButtonRole.Destructive,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val actionsNode = composeRule.onNodeWithTag("confirm_dialog_actions")
        actionsNode.assertIsDisplayed()
        val actionsBounds = actionsNode.getUnclippedBoundsInRoot()
        assertTrue(
            "[$formFactorName] confirm dialog actions top (${actionsBounds.top}) must be >= 0dp",
            actionsBounds.top >= 0.dp,
        )
        assertTrue(
            "[$formFactorName] confirm dialog actions bottom (${actionsBounds.bottom}) must stay inside viewport (${heightDp}dp)",
            actionsBounds.bottom <= heightDp.dp + 2.dp,
        )
        assertTrue(
            "[$formFactorName] confirm dialog actions right (${actionsBounds.right}) must stay inside viewport (${widthDp}dp)",
            actionsBounds.right <= widthDp.dp + 2.dp,
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} ({1}x{2}dp, font={3}x)")
        fun formFactors(): List<Array<Any>> = listOf(
            // Portrait phones (regression guards)
            arrayOf("small_phone_portrait", 360, 780, 1.0f),
            arrayOf("standard_phone_portrait", 411, 915, 1.0f),
            arrayOf("phone_portrait_large_font", 393, 851, 1.3f),
            // Phone landscape (short height + wide width)
            arrayOf("small_phone_landscape", 740, 360, 1.0f),
            arrayOf("standard_phone_landscape", 851, 393, 1.0f),
            // Split-screen & Foldable
            arrayOf("split_screen_breakpoint", 600, 800, 1.0f),
            arrayOf("compact_landscape_split", 600, 420, 1.0f),
            arrayOf("foldable_inner_portrait", 673, 841, 1.0f),
            arrayOf("foldable_inner_landscape", 841, 673, 1.0f),
            // Tablets
            arrayOf("tablet_portrait", 800, 1280, 1.0f),
            arrayOf("tablet_landscape", 1280, 800, 1.0f),
        )
    }
}
