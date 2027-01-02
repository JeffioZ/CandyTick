package io.candy.tick.ui.common

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.model.parseMarkdown
import io.candy.tick.core.ui.LocalImageHttpClient
import io.candy.tick.data.model.ThemeMode
import io.candy.tick.ui.theme.CandyTickTheme
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import top.yukonga.miuix.kmp.basic.Scaffold

/**
 * [CandyMarkdown] 组合渲染与交互回归测试（Robolectric + Jetpack Compose UI Test）：
 * 覆盖 multiplatform-markdown-renderer 0.47.0 升级后的核心渲染与交互路径：
 * - 链接文本内的字面方括号保留与点击回调（PR #686）；
 * - 自定义 `CODE_SPAN` / `STRONG` annotator 与 `ExtendedSpans` 协作；
 * - 带链接的徽章/图片与独立预览图的点击路由分流（PR #703 + `nonImageLinkedUrls`）；
 * - 自定义 `CandyMarkdownTable` / `CandyCodeBlock` 与居中模式渲染；
 * - `LazyColumn` 内多块图文组合布局（PR #698 / #702）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CandyMarkdownRenderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val offlineImageClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val req = chain.request()
            val url = req.url.toString()
            val (contentType, bodyBytes) = if (url.endsWith(".svg") || "shields.io" in url) {
                "image/svg+xml" to TINY_SVG_BYTES
            } else {
                "image/png" to TINY_PNG_BYTES
            }
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(bodyBytes.toResponseBody(contentType.toMediaType()))
                .build()
        }
        .build()

    @Before
    fun setupDevice() {
        RuntimeEnvironment.setQualifiers("w411dp-h915dp-port-xxhdpi")
        clearMarkdownParsedStateCache()
    }

    @Test
    fun inlineLinkWithLiteralBrackets_preservesBracketsAndDispatchesLinkClick() {
        val md = "查看 [[v2.2] Release Notes](https://example.com/releases/v2.2) 了解详情"
        val clickedLinks = mutableListOf<String>()

        composeRule.setContent {
            RenderCandyMarkdown(
                markdown = md,
                onLinkClick = { clickedLinks += it },
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("[v2.2] Release Notes", substring = true)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("https://example.com/releases/v2.2"), clickedLinks)
    }

    @Test
    fun customInlineCodeAndCompactStrong_renderWithNarrowSpacingAndNoDroppedText() {
        val md = "调用`CandyMarkdown`组件并检查**关键状态**"

        composeRule.setContent {
            RenderCandyMarkdown(
                markdown = md,
                compact = true,
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("调用\u202FCandyMarkdown\u202F组件并检查关键状态")
            .assertIsDisplayed()
    }

    @Test
    fun linkedNonImageAndStandalonePreviewImage_routeClicksIndependently() {
        val md = """
            [![Release Badge](https://img.shields.io/badge/release-v2.2-blue.svg)](https://example.com/releases)

            ![Home Screenshot](https://example.com/home-screen.png#ct-w=200)
        """.trimIndent()
        val clickedLinks = mutableListOf<String>()
        val previewedImages = mutableListOf<String>()

        composeRule.setContent {
            RenderCandyMarkdown(
                markdown = md,
                onLinkClick = { clickedLinks += it },
                onImageClick = { url, _ -> previewedImages += url },
            )
        }
        composeRule.waitForIdle()

        val imageNodes = composeRule.onAllNodes(
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image),
            useUnmergedTree = true,
        )
        imageNodes.assertCountEquals(2)

        // 独立截图：触发图片预览，不走外链
        imageNodes[1]
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("https://example.com/home-screen.png#ct-w=200"), previewedImages)
        assertTrue(clickedLinks.isEmpty())

        // 带外链的徽章图片：由 0.47.0 LinkedImage 路由至 onLinkClick，不触发图片预览
        imageNodes[0]
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("https://example.com/releases"), clickedLinks)
        assertEquals(1, previewedImages.size)
    }

    @Test
    fun customTableAndCodeFence_renderHeaderCellsAndCodeContent() {
        val md = """
            ## 构建信息

            | 模块 | 状态 |
            | --- | --- |
            | core:ui | 正常 |

            ```kotlin
            val version = "0.47.0"
            ```
        """.trimIndent()

        composeRule.setContent {
            RenderCandyMarkdown(markdown = md)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("构建信息").assertIsDisplayed()
        composeRule.onNodeWithText("模块", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("core:ui", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("正常", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("""val version = "0.47.0"""", substring = true).assertIsDisplayed()
    }

    @Test
    fun lazyColumnMultiChunkWithCenteredHeaderAndImages_laysOutCleanly() {
        val headerMd = "# CandyTick\n\n![Logo](https://example.com/logo.png#ct-w=96)"
        val bodyMd = "正文包含 [文档链接](https://example.com/docs) 与 `inlineCode`。"

        composeRule.setContent {
            CandyTickTheme(
                themeMode = ThemeMode.DARK,
                dynamicColor = false,
                glassEffect = false,
            ) {
                CompositionLocalProvider(LocalImageHttpClient provides offlineImageClient) {
                    LazyColumn(
                        modifier = Modifier
                            .width(380.dp)
                            .height(640.dp),
                    ) {
                        item(key = "header") {
                            CandyMarkdown(
                                markdown = headerMd,
                                preParsedState = parseMarkdown(headerMd),
                                alreadyNormalized = true,
                                centered = true,
                                enableSelection = false,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        item(key = "body") {
                            CandyMarkdown(
                                markdown = bodyMd,
                                preParsedState = parseMarkdown(bodyMd),
                                alreadyNormalized = true,
                                enableSelection = false,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("CandyTick").assertIsDisplayed()
        composeRule.onAllNodes(
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image),
            useUnmergedTree = true,
        ).assertCountEquals(1)[0].assertIsDisplayed()
        composeRule.onNodeWithText("文档链接", substring = true).assertIsDisplayed()
    }

    @Test
    fun imageViewerOverlay_mountedOutsideScaffold_dismissesOnFirstBackWithoutPoppingUnderlyingPage() {
        val controller = MarkdownImageViewerController()
        var underlyingBackCount = 0
        var backDispatcher: OnBackPressedDispatcher? = null

        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            CandyTickTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
                glassEffect = false,
            ) {
                CompositionLocalProvider(
                    LocalImageHttpClient provides offlineImageClient,
                    LocalMarkdownImageViewer provides controller,
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // 复现 MainActivity 真实层级：根 Scaffold（SubcomposeLayout）内部子组合页面/路由返回拦截，
                        // MarkdownImageViewerOverlay 作为其兄弟节点挂在外部
                        Scaffold(
                            containerColor = Color.Transparent,
                            contentWindowInsets = WindowInsets(0),
                        ) {
                            BackHandler(enabled = true) {
                                underlyingBackCount++
                            }
                        }
                        MarkdownImageViewerOverlay(controller)
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val dispatcher = requireNotNull(backDispatcher)

        // 打开图片查看器后，第一次返回必须直接关闭查看器，不能穿透到底层路由
        composeRule.runOnIdle {
            controller.open("https://example.com/screenshot.png")
        }
        composeRule.waitForIdle()
        assertNotNull(controller.activeRequest)

        composeRule.runOnIdle {
            dispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        assertNull("First back press must dismiss image viewer", controller.activeRequest)
        assertEquals("First back press must not pop underlying page", 0, underlyingBackCount)

        // 查看器关闭后立即注销拦截，下一次返回正常交还给底层页面
        composeRule.runOnIdle {
            dispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        assertEquals(1, underlyingBackCount)

        // 再次打开不同请求 id 的查看器，仍应在第一次返回即关闭
        composeRule.runOnIdle {
            controller.open("https://example.com/screenshot-2.png")
        }
        composeRule.waitForIdle()
        assertNotNull(controller.activeRequest)

        composeRule.runOnIdle {
            dispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        assertNull(controller.activeRequest)
        assertEquals(1, underlyingBackCount)
    }

    @Test
    fun asyncParse_andSelectionContainer_renderNormalizedMarkdownCorrectly() {
        val rawMd = """
            ### 异步解析测试

            **粗体文字** 与 `inline_code` 正常展示。
        """.trimIndent()

        composeRule.setContent {
            CandyTickTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
                glassEffect = false,
            ) {
                CompositionLocalProvider(LocalImageHttpClient provides offlineImageClient) {
                    Box(modifier = Modifier.width(380.dp)) {
                        CandyMarkdown(
                            markdown = rawMd,
                            preParsedState = null,
                            alreadyNormalized = false,
                            enableSelection = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodes(
                SemanticsMatcher.expectValue(SemanticsProperties.Text, listOf(androidx.compose.ui.text.AnnotatedString("异步解析测试"))),
            ).fetchSemanticsNodes().isNotEmpty() ||
                runCatching {
                    composeRule.onNodeWithText("异步解析测试", substring = true).fetchSemanticsNode()
                    true
                }.getOrDefault(false)
        }
        composeRule.onNodeWithText("异步解析测试", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("粗体文字", substring = true).assertIsDisplayed()
    }

    @Test
    fun imageViewerOverlay_overOpenCandyDialog_dismissesViewerFirstOnBack() {
        val controller = MarkdownImageViewerController()
        var sheetVisible by androidx.compose.runtime.mutableStateOf(true)
        var backDispatcher: OnBackPressedDispatcher? = null

        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            CandyTickTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
                glassEffect = false,
            ) {
                CompositionLocalProvider(
                    LocalImageHttpClient provides offlineImageClient,
                    LocalMarkdownImageViewer provides controller,
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Scaffold(
                            containerColor = Color.Transparent,
                            contentWindowInsets = WindowInsets(0),
                        ) {
                            CandyDialog(
                                show = sheetVisible,
                                onDismissRequest = { sheetVisible = false },
                                title = "测试浮层",
                                trackOccupancy = false,
                            ) {
                                Box(modifier = Modifier.height(80.dp))
                            }
                        }
                        MarkdownImageViewerOverlay(controller)
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val dispatcher = requireNotNull(backDispatcher)

        composeRule.runOnIdle { controller.open("https://example.com/sheet-img.png") }
        composeRule.waitForIdle()
        assertNotNull(controller.activeRequest)
        assertTrue(sheetVisible)

        // First back closes image viewer, keeping the CandyDialog open
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertNull(controller.activeRequest)
        assertTrue("CandyDialog must stay open after dismissing image viewer", sheetVisible)

        // Second back closes the CandyDialog
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertFalse(sheetVisible)
    }

    @androidx.compose.runtime.Composable
    private fun RenderCandyMarkdown(
        markdown: String,
        compact: Boolean = false,
        centered: Boolean = false,
        onLinkClick: (String) -> Unit = {},
        onImageClick: ((String, String) -> Unit)? = null,
    ) {
        CandyTickTheme(
            themeMode = ThemeMode.LIGHT,
            dynamicColor = false,
            glassEffect = false,
        ) {
            CompositionLocalProvider(LocalImageHttpClient provides offlineImageClient) {
                Box(modifier = Modifier.width(380.dp)) {
                    CandyMarkdown(
                        markdown = markdown,
                        preParsedState = parseMarkdown(markdown),
                        alreadyNormalized = true,
                        compact = compact,
                        centered = centered,
                        enableSelection = false,
                        onLinkClick = onLinkClick,
                        onImageClick = onImageClick,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    private companion object {
        val TINY_SVG_BYTES = """<svg xmlns="http://www.w3.org/2000/svg" width="88" height="20"></svg>"""
            .toByteArray(Charsets.UTF_8)

        // 1×1 transparent PNG
        val TINY_PNG_BYTES = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
            0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4.toByte(),
            0x89.toByte(), 0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41,
            0x54, 0x78, 0x9C.toByte(), 0x63, 0x00, 0x01, 0x00, 0x00,
            0x05, 0x00, 0x01, 0x0D, 0x0A, 0x2D, 0xB4.toByte(), 0x00,
            0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(),
            0x42, 0x60, 0x82.toByte(),
        )
    }
}
