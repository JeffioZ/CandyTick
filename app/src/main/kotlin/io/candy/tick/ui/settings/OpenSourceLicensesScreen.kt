package io.candy.tick.ui.settings

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.common.CandyBrandMark
import io.candy.tick.ui.common.CandySheet
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.SecondaryScrollToTopBar
import io.candy.tick.ui.common.SheetScrollToTopTitle
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.rememberExternalUriHandler
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.ui.common.sheetCardBorderColor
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
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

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
            overscrollEffect = null,
            modifier = Modifier
                .fillMaxSize()
                .overScrollVertical(isEnabled = { motionEnabled })
                .scrollEndHaptic()
                .candyScrollBar(
                    state = listState,
                    trackPadding = PaddingValues(
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + 32.dp,
                    ),
                )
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
                SelfLicenseHeaderCard(
                    entry = OpenSourceCatalog.selfEntry,
                    onClick = { openEntry(OpenSourceCatalog.selfEntry) },
                    modifier = Modifier.padding(top = 12.dp),
                )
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

/** 顶部本应用开源声明头卡：以品牌符号建立身份锚点，协议标签与下方第三方保持统一中性色。 */
@Composable
private fun SelfLicenseHeaderCard(
    entry: OpenSourceEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val brandBoxShape = RoundedCornerShape(CandyRadius.Inner)

    CandyCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(brandBoxShape)
                    .background(scheme.surfaceContainerHigh, brandBoxShape)
                    .border(CandyStroke.Hairline, scheme.outline, brandBoxShape),
                contentAlignment = Alignment.Center,
            ) {
                CandyBrandMark(size = 24.dp)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = entry.name,
                    style = MiuixTheme.textStyles.title4,
                    color = scheme.onSurfaceContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(entry.summaryRes),
                    style = MiuixTheme.textStyles.footnote1,
                    color = scheme.onSurfaceContainerVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                entry.license?.spdx?.let { LicensePill(text = it) }
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = scheme.onSurfaceContainerVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun LicenseRowDivider() {
    top.yukonga.miuix.kmp.basic.HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = CandyStroke.Hairline,
    )
}

@Composable
private fun LicenseEntryRow(
    entry: OpenSourceEntry,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = entry.name,
                style = MiuixTheme.textStyles.headline1,
                color = scheme.onSurfaceContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(entry.summaryRes),
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onSurfaceContainerVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            entry.license?.spdx?.let { LicensePill(text = it) }
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = scheme.onSurfaceContainerVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/** 全页与详情浮层统一的等宽中性协议标签（遵循 DESIGN.md 20dp 等高微胶囊体系）。 */
@Composable
private fun LicensePill(text: String) {
    val scheme = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(CandyRadius.Badge)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(scheme.surfaceContainerHigh, shape)
            .border(CandyStroke.Hairline, scheme.outline, shape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MonoTokenStyle,
            color = scheme.onSurfaceContainerVariant,
            maxLines = 1,
            softWrap = false,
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
    val scheme = MiuixTheme.colorScheme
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

        // 三段式无嵌套滚动结构：外层先保底部主按钮与顶部元信息头，剩余空间全给正文滚动区（最高 360dp）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val detailCardShape = RoundedCornerShape(CandyRadius.Control)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .clip(detailCardShape)
                    .background(sheetCardColor(), detailCardShape)
                    .border(CandyStroke.Hairline, sheetCardBorderColor(), detailCardShape),
            ) {
                SelectionContainer {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val hasLicense = active.license != null
                        val hasVersion = active.version.isNotBlank()
                        val hasSourceSlug = !hasLicense && active.sourceSlug.isNotBlank()
                        if (hasLicense || hasVersion || hasSourceSlug) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                active.license?.let { LicensePill(text = it.spdx) }
                                if (hasVersion) {
                                    Text(
                                        text = active.version,
                                        style = MonoTokenStyle,
                                        color = scheme.onSurfaceContainerVariant,
                                    )
                                }
                                if (hasSourceSlug) {
                                    Text(
                                        text = active.sourceSlug,
                                        style = MonoTokenStyle,
                                        color = scheme.onSurfaceContainerVariant,
                                    )
                                }
                            }
                        }
                        Text(
                            text = stringResource(active.summaryRes),
                            style = MiuixTheme.textStyles.body2,
                            color = scheme.onSurfaceContainer,
                        )
                        if (active.copyright.isNotBlank()) {
                            Text(
                                text = active.copyright,
                                style = MiuixTheme.textStyles.footnote2,
                                color = scheme.onSurfaceContainerVariant,
                            )
                        }
                    }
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
                        .weight(1f, fill = false)
                        .heightIn(max = 360.dp)
                        .candyScrollBar(
                            state = scroll,
                            trackPadding = PaddingValues(vertical = 8.dp),
                        )
                        .verticalScroll(scroll)
                        .padding(start = 14.dp, end = 18.dp, top = 12.dp, bottom = 12.dp),
                ) {
                    SelectionContainer {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (active.moduleVersions.isNotEmpty()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    active.moduleVersions.forEach { item ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = item.module,
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = scheme.onSurfaceContainerVariant,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                text = item.version,
                                                style = MonoTokenStyle,
                                                color = scheme.onSurfaceContainer,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(CandyStroke.Hairline)
                                        .background(sheetDividerColor()),
                                )
                            }
                            Text(
                                text = bodyText,
                                style = MiuixTheme.textStyles.footnote1,
                                color = scheme.onSurfaceContainer,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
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
