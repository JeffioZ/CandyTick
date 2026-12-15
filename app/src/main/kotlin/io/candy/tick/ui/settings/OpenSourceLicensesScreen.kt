package io.candy.tick.ui.settings

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.data.model.AppIconMode
import io.candy.tick.ui.common.CandyAppIconBadge
import io.candy.tick.ui.common.CandyDialog
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.SecondaryScrollToTopBar
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.rememberExternalUriHandler
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.isScrolledPastTop
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.captureGlassBackdrop
import io.candy.tick.ui.theme.rememberOptionalGlassBackdrop
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.MonoTokenStyle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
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

    val topBackdrop = rememberOptionalGlassBackdrop()
    val isListScrolled by remember { androidx.compose.runtime.derivedStateOf { listState.isScrolledPastTop } }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            SecondaryScrollToTopBar(
                title = stringResource(R.string.settings_about_candytick),
                onBack = onBack,
                onTitleClick = { scope.launch { listState.scrollToTop(motionEnabled) } },
                backdrop = topBackdrop,
                isContentScrolled = isListScrolled,
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            overscrollEffect = null,
            modifier = Modifier
                .fillMaxSize()
                .captureGlassBackdrop(topBackdrop)
                .background(MiuixTheme.colorScheme.background)
                .overScrollVertical(isEnabled = { motionEnabled })
                .scrollEndHaptic()
                .candyScrollBar(
                    state = listState,
                    trackPadding = PaddingValues(
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + 32.dp,
                    ),
                )
                .then(
                    if (topBackdrop == null) {
                        Modifier.topEdgeFeather(
                            progress = { topFeatherProgress(listState) },
                            topOffset = padding.calculateTopPadding(),
                        )
                    } else {
                        Modifier
                    },
                ),
            contentPadding = PaddingValues(
                start = CandySpacing.ScreenHorizontal,
                end = CandySpacing.ScreenHorizontal,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 32.dp,
            ),
        ) {
            item(key = "brand_header") {
                AboutBrandHeader(
                    modifier = Modifier.padding(top = 16.dp, bottom = 12.dp),
                )
            }

            item(key = "project") {
                SettingsGroup(
                    title = stringResource(R.string.settings_about_section_project),
                    topPadding = 8.dp,
                ) {
                    SettingRow(
                        icon = ImageVector.vectorResource(R.drawable.ic_external_link),
                        title = stringResource(R.string.settings_github_repo),
                        summary = stringResource(R.string.settings_github_repo_summary),
                        onClick = { links.openUri("https://github.com/JeffioZ/CandyTick") },
                    )
                    RowDivider()
                    top.yukonga.miuix.kmp.preference.ArrowPreference(
                        modifier = Modifier.fillMaxWidth(),
                        title = stringResource(R.string.settings_open_source_license),
                        summary = stringResource(OpenSourceCatalog.selfEntry.summaryRes),
                        startAction = {
                            PrefLeadingIcon(icon = ImageVector.vectorResource(R.drawable.ic_scale))
                        },
                        endActions = {
                            OpenSourceCatalog.selfEntry.license?.spdx?.let { LicensePill(text = it) }
                        },
                        onClick = { openEntry(OpenSourceCatalog.selfEntry) },
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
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

/** 一站式「关于 CandyTick」顶部品牌身份区：随桌面图标风格联动，居中克制呈现版本与一句话定位。 */
@Composable
private fun AboutBrandHeader(
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val app = LocalContext.current.applicationContext as CandyTickApp
    val appIconMode by remember(app) {
        app.container.appStateStore.state
            .map { it.settings.appIconMode }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = remember(app) { app.container.appStateStore.state.value.settings.appIconMode },
    )
    val darkTheme = LocalDarkTheme.current
    val resolvedIconMode = when (appIconMode) {
        AppIconMode.LIGHT -> AppIconMode.LIGHT
        AppIconMode.DARK -> AppIconMode.DARK
        AppIconMode.SYSTEM -> if (darkTheme) AppIconMode.DARK else AppIconMode.LIGHT
    }
    val localVersion = remember(app) { app.container.selfUpdater.localVersionName() }
    val buildNumber = stringResource(R.string.app_build_number).trim()
    val versionLine = localVersion
        ?.substringBefore('+')
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let { v ->
            val display = "v${io.candy.tick.util.VersionCompare.displayVersion(v)}"
            if (buildNumber.isNotEmpty()) "$display ($buildNumber)" else display
        }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CandyAppIconBadge(
            mode = resolvedIconMode,
            size = 60.dp,
            cornerRadius = 17.dp,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Text(
            text = stringResource(R.string.app_name),
            style = MiuixTheme.textStyles.title3,
            color = scheme.onSurface,
            maxLines = 1,
        )
        if (versionLine != null) {
            Text(
                text = versionLine,
                style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurfaceContainerVariant,
                maxLines = 1,
            )
        }
        Text(
            text = stringResource(R.string.settings_about_tagline),
            style = MiuixTheme.textStyles.footnote1.copy(
                lineBreak = androidx.compose.ui.text.style.LineBreak.Heading,
            ),
            color = scheme.onSurfaceContainerVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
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
    top.yukonga.miuix.kmp.preference.ArrowPreference(
        modifier = Modifier.fillMaxWidth(),
        title = entry.name,
        summary = stringResource(entry.summaryRes),
        endActions = {
            entry.license?.spdx?.let { LicensePill(text = it) }
        },
        onClick = onClick,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    )
}

/** 全页与详情浮层统一的等宽中性协议标签（遵循 DESIGN.md 20dp 等高微胶囊体系）。 */
@Composable
private fun LicensePill(text: String) {
    val scheme = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .squircleSurface(color = scheme.surfaceContainerHigh, cornerRadius = CandyRadius.Badge)
            .squircleBorder(width = CandyStroke.Hairline, color = scheme.outline, cornerRadius = CandyRadius.Badge)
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

    CandyDialog(
        show = show && active != null,
        title = active?.name,
        onDismissRequest = onDismiss,
    ) {
        if (active == null) return@CandyDialog
        val creditNote = active.creditNoteRes?.let { stringResource(it) }
        val bodyText = creditNote ?: remember(active.id) { OpenSourceCatalog.licenseBody(active) }

        // 三段式无嵌套滚动结构：外层先保底部主按钮与顶部元信息头，剩余空间全给正文滚动区（最高 360dp）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height * 0.72f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            io.candy.tick.ui.common.SheetCard(
                modifier = Modifier.weight(1f, fill = false),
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

                top.yukonga.miuix.kmp.basic.HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    thickness = CandyStroke.Hairline,
                    color = sheetDividerColor(),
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
                                top.yukonga.miuix.kmp.basic.HorizontalDivider(
                                    thickness = CandyStroke.Hairline,
                                    color = sheetDividerColor(),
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
