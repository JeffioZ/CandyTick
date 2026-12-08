package io.candy.tick.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.common.CandySheet
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.SecondaryScrollToTopBar
import io.candy.tick.ui.common.SheetScrollToTopTitle
import io.candy.tick.ui.common.rememberExternalUriHandler
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.ui.common.sheetCardColor
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.MonoTokenStyle
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun OpenSourceLicensesScreen(
    onBack: () -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val motionEnabled = rememberMotionEnabled()
    val links = rememberExternalUriHandler()

    var selectedEntryId by rememberSaveable { mutableStateOf<String?>(null) }
    var sheetVisible by rememberSaveable { mutableStateOf(false) }

    fun openEntry(entry: OpenSourceEntry) {
        selectedEntryId = entry.id
        sheetVisible = true
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.background),
            ) {
                SecondaryScrollToTopBar(
                    title = stringResource(R.string.settings_license),
                    onBack = onBack,
                    onTitleClick = { scope.launch { listState.scrollToTop(motionEnabled) } },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .topEdgeFeather(
                    progress = { topFeatherProgress(listState) },
                    topOffset = padding.calculateTopPadding(),
                ),
            contentPadding = PaddingValues(
                start = CandySpacing.ScreenHorizontal,
                end = CandySpacing.ScreenHorizontal,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 32.dp,
            ),
        ) {
            item(key = "self") {
                CandyCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                ) {
                    LicenseEntryRow(
                        entry = OpenSourceCatalog.selfEntry,
                        inGroup = false,
                        onClick = { openEntry(OpenSourceCatalog.selfEntry) },
                    )
                }
            }

            item(key = "libraries") {
                SettingsGroup(title = stringResource(R.string.licenses_group_libraries)) {
                    OpenSourceCatalog.libraries.forEachIndexed { index, entry ->
                        if (index > 0) LicenseRowDivider()
                        LicenseEntryRow(
                            entry = entry,
                            onClick = { openEntry(entry) },
                        )
                    }
                }
            }

            item(key = "credits") {
                SettingsGroup(title = stringResource(R.string.licenses_group_credits)) {
                    OpenSourceCatalog.credits.forEachIndexed { index, entry ->
                        if (index > 0) LicenseRowDivider()
                        LicenseEntryRow(
                            entry = entry,
                            onClick = { openEntry(entry) },
                        )
                    }
                }
            }
        }
    }

    val activeEntry = selectedEntryId?.let(OpenSourceCatalog::findById)
    LicenseDetailSheet(
        show = sheetVisible && activeEntry != null,
        entry = activeEntry,
        onOpenUrl = { url -> links.openUri(url) },
        onDismiss = { sheetVisible = false },
    )
}

@Composable
private fun LicenseRowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(CandyStroke.Hairline)
            .background(MiuixTheme.colorScheme.dividerLine),
    )
}

@Composable
private fun LicenseEntryRow(
    entry: OpenSourceEntry,
    inGroup: Boolean = true,
    onClick: () -> Unit,
) {
    val defaultIndication = androidx.compose.foundation.LocalIndication.current
    val rowIndication = if (inGroup) io.candy.tick.ui.common.rememberInsetRowIndication(cornerRadius = CandyRadius.Control) else defaultIndication
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.LocalIndication provides rowIndication) {
        BasicComponent(
            modifier = Modifier.fillMaxWidth(),
            title = entry.name,
            summary = stringResource(entry.summaryRes),
            endActions = {
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.LocalIndication provides defaultIndication) {
                    val spdx = entry.license?.spdx
                    if (spdx != null) {
                        Spacer(Modifier.width(12.dp))
                        LicensePill(spdx = spdx, accent = entry.isSelf)
                    }
                }
            },
            onClick = onClick,
            insideMargin = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = 12.dp,
            ),
        )
    }
}

@Composable
private fun LicensePill(spdx: String, accent: Boolean = false) {
    val scheme = MiuixTheme.colorScheme
    val bg = if (accent) scheme.primaryContainer else scheme.surfaceContainerHigh
    val fg = if (accent) scheme.onPrimaryContainer else scheme.onBackgroundVariant
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(CandyRadius.Badge))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = spdx,
            style = MonoTokenStyle.copy(
                fontSize = MiuixTheme.textStyles.footnote2.fontSize,
                lineHeight = MiuixTheme.textStyles.footnote2.lineHeight,
                fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LicenseDetailSheet(
    show: Boolean,
    entry: OpenSourceEntry?,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scroll = rememberScrollState()
    // 退场动画期间保留最后一次展示的条目，防止关闭瞬间标题与正文闪空
    var cachedEntry by remember { mutableStateOf(entry) }
    if (show && entry != null) cachedEntry = entry
    val active = if (show && entry != null) entry else cachedEntry

    LaunchedEffect(show, active?.id) {
        if (show) scroll.scrollTo(0)
    }

    CandySheet(
        show = show && active != null,
        onDismissRequest = onDismiss,
        startAction = {
            if (active != null) {
                SheetScrollToTopTitle(
                    text = active.name,
                    canScroll = scroll.canScrollBackward,
                    scrollToTop = scroll::scrollToTop,
                )
            }
        },
    ) {
        if (active == null) return@CandySheet
        val creditNote = active.creditNoteRes?.let { stringResource(it) }
        val bodyText = creditNote ?: remember(active.id) { OpenSourceCatalog.licenseBody(active) }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 6.dp, bottom = 16.dp),
        ) {
            val reservedChrome = 168.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val maxBodyHeight = minOf(340.dp, (maxHeight - reservedChrome).coerceAtLeast(104.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 单张 12dp 浮层卡（与全站浮层内卡统一）：上段固定摘要头 + 细分隔线 + 下段自适应可滚动正文
                val detailCardShape = RoundedCornerShape(CandyRadius.Control)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(detailCardShape)
                        .background(sheetCardColor(), detailCardShape)
                        .border(CandyStroke.Hairline, sheetDividerColor(), detailCardShape),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (active.badgeText.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(CandyRadius.Badge))
                                    .background(MiuixTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = active.badgeText,
                                    style = MonoTokenStyle.copy(
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = MiuixTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            text = stringResource(active.summaryRes),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onBackgroundVariant,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .height(CandyStroke.Hairline)
                            .background(sheetDividerColor()),
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxBodyHeight)
                            .verticalScroll(scroll)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        SelectionContainer {
                            Text(
                                text = bodyText,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                PrimaryButton(
                    text = stringResource(
                        if (active.isSelf) R.string.licenses_view_full_on_github
                        else R.string.licenses_open_project_home,
                    ),
                    leadingIcon = R.drawable.ic_external_link,
                    onClick = { onOpenUrl(active.url) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
