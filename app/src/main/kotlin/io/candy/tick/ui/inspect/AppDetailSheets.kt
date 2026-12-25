package io.candy.tick.ui.inspect

import androidx.compose.ui.semantics.Role

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.interaction.MutableInteractionSource

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.candy.tick.R
import io.candy.tick.inspect.AppDetailData
import io.candy.tick.inspect.CloudLibDetail
import io.candy.tick.inspect.ElfInfo
import io.candy.tick.inspect.FeatureBadge
import io.candy.tick.inspect.LaunchActivityItem
import io.candy.tick.inspect.PermissionItem
import io.candy.tick.inspect.RuleEntity
import io.candy.tick.inspect.RulesRepo
import io.candy.tick.inspect.rules.CloudDetailFetchResult
import io.candy.tick.inspect.rules.RulesUpdater
import io.candy.tick.ui.common.AppIconImage
import io.candy.tick.ui.common.CandyDialog
import io.candy.tick.core.ui.FeedbackController
import io.candy.tick.core.ui.showMessage
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.rememberFeedbackController
import io.candy.tick.ui.common.LoadingDots
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.OptionRow
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.SecondaryButton
import io.candy.tick.ui.common.SheetCard
import io.candy.tick.ui.common.SheetChoiceRow
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.sheetCardBorderColor
import io.candy.tick.ui.common.sheetCardColor
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class ExternalHandlerApp(
    val label: String,
    val packageName: String,
    val className: String,
)

/**
 * Tap app icon in App Detail header → 「进一步操作」 4-column action grid.
 * Aligns with LibChecker: Launch / App Settings / Share + external `queryIntentActivities` apps.
 * External `.apk` mode hides Launch / App Settings.
 */
@Composable
internal fun FurtherActionsSheet(
    show: Boolean,
    detail: AppDetailData,
    onLaunchClick: () -> Unit,
    onCheckStoreUpdate: (() -> Unit)? = null,
    linkedRepoLabel: String? = null,
    onOpenLinkedRepo: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val externalApps = remember(show, detail.packageName, detail.isExternalApk) {
        if (!show || detail.isExternalApk) emptyList() else queryExternalMarketApps(context, detail.packageName)
    }
    CandyDialog(
        show = show,
        title = stringResource(R.string.inspect_further_actions),
        onDismissRequest = onDismiss,
    ) {
        val scheme = MiuixTheme.colorScheme
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = LocalWindowInfo.current.containerDpSize.height * 0.65f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!detail.isExternalApk) {
                    ActionGridTile(
                        label = stringResource(R.string.inspect_action_launch),
                        iconRes = R.drawable.ic_external_link,
                        circleBg = scheme.primaryContainer,
                        iconTint = scheme.onPrimaryContainer,
                        onClick = {
                            onDismiss()
                            onLaunchClick()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    ActionGridTile(
                        label = stringResource(R.string.inspect_action_settings),
                        iconRes = R.drawable.ic_settings,
                        circleBg = sheetCardColor(),
                        borderColor = sheetCardBorderColor(),
                        iconTint = scheme.onSurface,
                        onClick = {
                            onDismiss()
                            openSystemAppDetails(context, detail.packageName)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                ActionGridTile(
                    label = stringResource(R.string.inspect_action_share),
                    iconRes = R.drawable.ic_share,
                    circleBg = sheetCardColor(),
                    borderColor = sheetCardBorderColor(),
                    iconTint = scheme.onSurface,
                    onClick = {
                        onDismiss()
                        shareAppSummary(context, detail)
                    },
                    modifier = Modifier.weight(1f),
                )
                if (detail.isExternalApk) {
                    Spacer(Modifier.weight(2f))
                } else if (onCheckStoreUpdate != null) {
                    ActionGridTile(
                        label = stringResource(R.string.inspect_action_check_update),
                        iconRes = R.drawable.ic_store,
                        circleBg = sheetCardColor(),
                        borderColor = sheetCardBorderColor(),
                        iconTint = scheme.onSurface,
                        onClick = {
                            onDismiss()
                            onCheckStoreUpdate()
                        },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }

            if (!detail.isExternalApk && linkedRepoLabel != null && onOpenLinkedRepo != null) {
                HorizontalDivider(
                    thickness = CandyStroke.Hairline,
                    color = sheetDividerColor(),
                )
                SheetCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    onDismiss()
                                    onOpenLinkedRepo()
                                },
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_book_open),
                            contentDescription = null,
                            tint = scheme.primaryVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.inspect_linked_repo_title),
                            style = MiuixTheme.textStyles.footnote1,
                            color = scheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            text = linkedRepoLabel,
                            style = io.candy.tick.ui.theme.MonoTokenStyle,
                            color = scheme.onSurfaceContainerVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_right),
                            contentDescription = null,
                            tint = scheme.onSurfaceContainerVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }

            if (externalApps.isNotEmpty()) {
                HorizontalDivider(
                    thickness = CandyStroke.Hairline,
                    color = sheetDividerColor(),
                )
                externalApps.chunked(4).forEach { rowApps ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowApps.forEach { ext ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .squircleClip(CandyRadius.Inner)
                                    .clickable {
                                        onDismiss()
                                        launchMarketActivity(context, ext, detail.packageName)
                                    }
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                PackageIconView(
                                    packageName = ext.packageName,
                                    size = 44.dp,
                                    corner = 11.dp,
                                )
                                Text(
                                    text = ext.label,
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        repeat(4 - rowApps.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionGridTile(
    label: String,
    iconRes: Int,
    circleBg: Color,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
) {
    Column(
        modifier = modifier
            .squircleClip(CandyRadius.Inner)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(circleBg)
                .then(
                    if (borderColor != null) {
                        Modifier.border(CandyStroke.Hairline, borderColor, CircleShape)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(iconRes),
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 「备选的启动方式」 — shown when an app exposes >1 launcher entry.
 */
@Composable
internal fun LaunchAlternativesSheet(
    show: Boolean,
    activities: List<LaunchActivityItem>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    CandyDialog(
        show = show,
        title = stringResource(R.string.inspect_launch_alternatives),
        onDismissRequest = onDismiss,
    ) {
        SheetCard {
            activities.forEachIndexed { idx, act ->
                SheetChoiceRow(
                    title = act.label,
                    summary = act.className,
                    inCard = true,
                    onClick = {
                        onDismiss()
                        launchSpecificActivity(context, act)
                    },
                )
                if (idx < activities.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = CandyStroke.Hairline,
                        color = sheetDividerColor(),
                    )
                }
            }
        }
    }
}

/**
 * `(i)` 应用信息浮层 — 2 tabs: 「应用属性」 / 「语言资源」.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppInfoSheet(
    show: Boolean,
    properties: List<Pair<String, String>>,
    locales: List<String>,
    onDismiss: () -> Unit,
) {
    var tabIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(show) {
        if (show) tabIndex = 0
    }
    CandyDialog(
        show = show,
        title = stringResource(io.candy.tick.feature.inspect.R.string.inspect_app_info_title),
        onDismissRequest = onDismiss,
    ) {
        val scheme = MiuixTheme.colorScheme
        val motionEnabled = rememberMotionEnabled()
        val context = LocalContext.current
        val haptics = LocalHapticFeedback.current
        val indication = LocalIndication.current
        val contentViewportHeight = io.candy.tick.ui.common.AdaptiveLayout.sheetViewportHeight(
            windowHeight = LocalWindowInfo.current.containerDpSize.height,
            fraction = 0.48f,
            minHeight = 260.dp,
            maxHeight = 380.dp,
            maxViewportFraction = 0.52f,
        )
        val hasLocales = locales.isNotEmpty()
        val effectiveTab = if (hasLocales) tabIndex else 0
        val tabLabels = listOf(
            stringResource(R.string.inspect_app_props_tab),
            stringResource(R.string.inspect_app_locales_tab, locales.size),
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (hasLocales) {
                val isDark = LocalDarkTheme.current
                val isGlassSheet = io.candy.tick.ui.common.isGlassSheetSurface()
                val thumbBg = when {
                    isGlassSheet -> scheme.onSurface.copy(alpha = if (isDark) 0.14f else 0.10f)
                    isDark -> scheme.surfaceContainerHigh
                    else -> scheme.surfaceContainer
                }
                TabRowWithContour(
                    tabs = tabLabels,
                    selectedTabIndex = effectiveTab,
                    onTabSelected = { tabIndex = it },
                    height = 42.dp,
                    cornerRadius = CandyRadius.Compact,
                    modifier = Modifier.squircleBorder(
                        width = CandyStroke.Hairline,
                        color = sheetCardBorderColor(),
                        cornerRadius = CandyRadius.Compact,
                    ),
                    colors = TabRowDefaults.tabRowColors(
                        backgroundColor = sheetCardColor(),
                        contentColor = scheme.onSurfaceContainerVariant,
                        selectedBackgroundColor = thumbBg,
                        selectedContentColor = scheme.onSurface,
                    ),
                )
            }

            AnimatedContent(
                targetState = effectiveTab,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (hasLocales) Modifier.height(contentViewportHeight)
                        else Modifier.heightIn(max = contentViewportHeight),
                    ),
                transitionSpec = {
                    if (!motionEnabled) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        val direction = if (targetState > initialState) 1 else -1
                        val enter = fadeIn(
                            tween(Motion.PHASE, delayMillis = Motion.PRESS / 2, easing = Motion.Decelerate),
                        ) + slideInHorizontally(
                            tween(Motion.PHASE, delayMillis = Motion.PRESS / 2, easing = Motion.Decelerate),
                            initialOffsetX = { fullWidth -> direction * (fullWidth / 12) },
                        )
                        val exit = fadeOut(
                            tween(Motion.PRESS, easing = Motion.Decelerate),
                        ) + slideOutHorizontally(
                            tween(Motion.PRESS, easing = Motion.Decelerate),
                            targetOffsetX = { fullWidth -> -direction * (fullWidth / 16) },
                        )
                        enter togetherWith exit
                    }
                },
                label = "appInfoSheetTab",
            ) { page ->
                if (page == 0) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        SheetCard {
                            properties.forEachIndexed { idx, (k, v) ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            interactionSource = null,
                                            indication = indication,
                                            onClick = {},
                                            onLongClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                copyTextWithFeedback(context, k, v)
                                            },
                                        )
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = k,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = scheme.onSurfaceContainerVariant,
                                    )
                                    Text(
                                        text = v,
                                        style = MiuixTheme.textStyles.body2.copy(
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = scheme.onSurface,
                                    )
                                }
                                if (idx < properties.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        thickness = CandyStroke.Hairline,
                                        color = sheetDividerColor(),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    if (locales.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(sheetCardColor())
                                        .border(CandyStroke.Hairline, sheetCardBorderColor(), CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = ImageVector.vectorResource(R.drawable.ic_translate),
                                        contentDescription = null,
                                        tint = scheme.onSurfaceContainerVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.inspect_app_locales_empty),
                                    style = MiuixTheme.textStyles.body2,
                                    color = scheme.onSurfaceContainerVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                        ) {
                            SheetCard {
                                FlowRow(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    locales.forEach { loc ->
                                        val isGlassSheet = io.candy.tick.ui.common.isGlassSheetSurface()
                                        val chipBg = if (isGlassSheet) {
                                            scheme.onSurface.copy(alpha = if (LocalDarkTheme.current) 0.10f else 0.06f)
                                        } else {
                                            scheme.surfaceContainerHigh
                                        }
                                        Box(
                                            modifier = Modifier
                                                .squircleSurface(color = chipBg, cornerRadius = CandyRadius.Badge)
                                                .squircleBorder(
                                                    width = CandyStroke.Hairline,
                                                    color = sheetCardBorderColor(),
                                                    cornerRadius = CandyRadius.Badge,
                                                )
                                                .padding(horizontal = 10.dp, vertical = 5.dp),
                                        ) {
                                            Text(
                                                text = loc,
                                                style = MiuixTheme.textStyles.footnote1.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                ),
                                                color = scheme.onSurface,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Feature icon circle tap sheet (InstallSource / 16KB / Kotlin / Compose / AGP / Split / Xposed / Play / PWA).
 */
@Composable
internal fun FeatureDetailSheet(
    badge: FeatureBadge?,
    onOpenAppDetail: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    var displayedBadge by remember { mutableStateOf(badge) }
    if (badge != null) displayedBadge = badge
    CandyDialog(
        show = badge != null,
        title = displayedBadge?.title,
        summary = displayedBadge?.summary,
        onDismissRequest = onDismiss,
    ) {
        val item = displayedBadge ?: return@CandyDialog
        val scheme = MiuixTheme.colorScheme
        val context = LocalContext.current
        val haptics = LocalHapticFeedback.current
        val indication = LocalIndication.current
        val lines = item.detailLines
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = LocalWindowInfo.current.containerDpSize.height * 0.6f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val pkgRef = item.packageNameRef
            if (pkgRef != null) {
                SheetCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (onOpenAppDetail != null) {
                                    Modifier.clickable(
                                        interactionSource = null,
                                        indication = indication,
                                        onClick = {
                                            onDismiss()
                                            onOpenAppDetail(pkgRef)
                                        },
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PackageIconView(
                            packageName = pkgRef,
                            size = io.candy.tick.ui.common.AppIconSpec.CompactSize,
                            corner = io.candy.tick.ui.common.AppIconSpec.CompactCorner,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = item.summary,
                                style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = pkgRef,
                                style = MiuixTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
                                color = scheme.onSurfaceContainerVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (onOpenAppDetail != null) {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_right),
                                contentDescription = null,
                                tint = scheme.onSurfaceContainerVariant.copy(alpha = 0.55f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            } else if (lines.isNotEmpty()) {
                SheetCard {
                    lines.forEachIndexed { idx, (k, v) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    interactionSource = null,
                                    indication = indication,
                                    onClick = {},
                                    onLongClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        copyTextWithFeedback(context, k, v)
                                    },
                                )
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = k,
                                style = MiuixTheme.textStyles.footnote1,
                                color = scheme.onSurfaceContainerVariant,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Text(
                                text = v,
                                style = MiuixTheme.textStyles.body2.copy(
                                    fontWeight = FontWeight.Medium,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = scheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.End,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                        if (idx < lines.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                thickness = CandyStroke.Hairline,
                                color = sheetDividerColor(),
                            )
                        }
                    }
                }
            }
            val url = item.sourceUrl
            if (!url.isNullOrBlank()) {
                SecondaryButton(
                    text = stringResource(R.string.inspect_feature_open_doc),
                    onClick = {
                        io.candy.tick.util.runQuietly {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

internal data class LibDetailTarget(
    val name: String,
    val ruleType: Int,
    val rule: RuleEntity?,
    val elfInfo: ElfInfo? = null,
)

private data class LibDetailDisplayContent(
    val label: String?,
    val devTeam: String?,
    val contributors: String?,
    val description: String?,
    val url: String?,
)

/**
 * 「库详情」浮层 — aligns 100% with LibChecker:
 * - Library name header
 * - zh-Hans / English language switcher
 * - 5 fields: 标签 / 开发团队 / 规则贡献者 / 描述 / 相关链接
 * - Collapsible/inline `ELF 详情` section for native `.so` libraries (ELF class, 16KB page alignment, stripped, JNI_OnLoad, DT_NEEDED)
 */
@Composable
internal fun LibDetailSheet(
    target: LibDetailTarget?,
    rulesUpdater: RulesUpdater,
    repo: RulesRepo,
    preferredLang: String,
    onLanguageChange: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val rulesRevision by rulesUpdater.rulesDatabase.revision.collectAsStateWithLifecycle()
    val isRulesSyncing by rulesUpdater.syncing.collectAsStateWithLifecycle()
    val feedback = rememberFeedbackController()

    // 退场动效期间保留上一份目标及其展示状态，避免关闭瞬间内容清空闪烁或语言栏塌陷；
    // 网络拉取 LaunchedEffect 仍只响应非空 target，关闭时不触发额外请求。
    var displayedTarget by remember { mutableStateOf(target) }
    if (target != null) displayedTarget = target

    val initialCached = remember(displayedTarget, rulesRevision) {
        displayedTarget?.let { rulesUpdater.getCachedCloudDetail(it.name, it.ruleType, it.rule) }
    }
    var fetchResult by remember(displayedTarget) { mutableStateOf(initialCached) }
    // 未命中内存缓存时首帧即为 loading=true，杜绝首帧闪出「未收录」再切 loading 的双跳
    var loading by remember(displayedTarget) { mutableStateOf(displayedTarget != null && initialCached == null) }
    var resolvedRule by remember(displayedTarget) { mutableStateOf(displayedTarget?.rule) }
    var hasLocalRulesDb by remember(displayedTarget) { mutableStateOf(rulesUpdater.rulesDatabase.hasLocalDb) }
    var activeLang by remember(displayedTarget) { mutableStateOf(preferredLang) }
    var retryNonce by remember(displayedTarget) { mutableIntStateOf(0) }

    LaunchedEffect(target, repo, rulesRevision, retryNonce) {
        if (target == null) return@LaunchedEffect
        val cachedNow = if (retryNonce == 0) {
            rulesUpdater.getCachedCloudDetail(target.name, target.ruleType, target.rule)
        } else {
            null
        }
        if (cachedNow != null) {
            fetchResult = cachedNow
            loading = false
            return@LaunchedEffect
        }
        val startedAt = android.os.SystemClock.elapsedRealtime()
        loading = true
        val (localDbPresent, matchedRule) = withContext(Dispatchers.IO) {
            val present = rulesUpdater.rulesDatabase.hasLocalDb
            val rule = target.rule ?: if (present) {
                rulesUpdater.rulesDatabase.match(target.name, target.ruleType)
            } else {
                null
            }
            present to rule
        }
        hasLocalRulesDb = localDbPresent
        resolvedRule = matchedRule
        val fetched = rulesUpdater.fetchCloudDetail(
            repo = repo,
            libName = target.name,
            ruleType = target.ruleType,
            rule = matchedRule,
        )
        val elapsed = android.os.SystemClock.elapsedRealtime() - startedAt
        if (elapsed < 360L) {
            delay(360L - elapsed)
        }
        fetchResult = fetched
        loading = false
    }

    CandyDialog(
        show = target != null,
        title = stringResource(R.string.inspect_lib_detail_title),
        onDismissRequest = onDismiss,
    ) {
        val currentTarget = displayedTarget ?: return@CandyDialog
        val scheme = MiuixTheme.colorScheme
        val foundDetail = (fetchResult as? CloudDetailFetchResult.Found)?.detail
        val motionEnabled = rememberMotionEnabled()
        val isDark = LocalDarkTheme.current
        // 三档视口策略：
        // - 有 ELF 或已知命中本地规则/缓存时首帧锁定稳定高度，杜绝液态玻璃顶缘在加载展开时闪烁；
        // - 无 ELF 且未命中本地规则（大概率私有/未收录库）改用紧凑自适应高度 + animateContentSize，消除底部大片空白。
        val screenHeight = LocalWindowInfo.current.containerDpSize.height
        val hasElf = currentTarget.elfInfo?.isElf == true
        val initialExpectRich = hasElf || currentTarget.rule != null || initialCached is CloudDetailFetchResult.Found
        val maxCompactHeight = io.candy.tick.ui.common.AdaptiveLayout.sheetViewportHeight(
            windowHeight = screenHeight,
            fraction = 0.44f,
            minHeight = 260.dp,
            maxHeight = 360.dp,
            maxViewportFraction = 0.52f,
        )
        val elfHeight = io.candy.tick.ui.common.AdaptiveLayout.sheetViewportHeight(
            windowHeight = screenHeight,
            fraction = 0.56f,
            minHeight = 360.dp,
            maxHeight = 480.dp,
            maxViewportFraction = 0.56f,
        )
        val richHeight = io.candy.tick.ui.common.AdaptiveLayout.sheetViewportHeight(
            windowHeight = screenHeight,
            fraction = 0.40f,
            minHeight = 280.dp,
            maxHeight = 340.dp,
            maxViewportFraction = 0.52f,
        )
        val viewportModifier = when {
            hasElf -> Modifier.height(elfHeight)
            initialExpectRich -> Modifier.height(richHeight)
            else -> Modifier
                .heightIn(min = minOf(148.dp, maxCompactHeight), max = maxCompactHeight)
                .then(
                    if (motionEnabled) {
                        Modifier.animateContentSize(tween(Motion.PHASE, easing = Motion.Decelerate))
                    } else {
                        Modifier
                    },
                )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(viewportModifier)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val haptics = LocalHapticFeedback.current
            val copyLibName: (Boolean) -> Unit = { isLongPress ->
                haptics.performHapticFeedback(
                    if (isLongPress) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove,
                )
                copyTextWithFeedback(context, "libName", currentTarget.name)
            }
            val nameInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .squircleClip(CandyRadius.Compact)
                        .combinedClickable(
                            interactionSource = nameInteraction,
                            indication = LocalIndication.current,
                            onClickLabel = stringResource(R.string.action_copy),
                            onClick = { copyLibName(false) },
                            onLongClickLabel = stringResource(R.string.action_copy),
                            onLongClick = { copyLibName(true) },
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = currentTarget.name,
                        style = MiuixTheme.textStyles.body2.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = scheme.onSurfaceContainerVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_clipboard),
                        contentDescription = null,
                        tint = scheme.onSurfaceContainerVariant.copy(alpha = 0.72f),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            // 仅命中云端详情时平滑展开语言切换栏（位于固定高度视口内，不抖动外层浮层）
            androidx.compose.animation.AnimatedVisibility(
                visible = !loading && foundDetail != null && foundDetail.entries.size > 1,
                enter = if (motionEnabled) {
                    androidx.compose.animation.expandVertically(
                        tween(Motion.PHASE, easing = Motion.Decelerate),
                        expandFrom = Alignment.Top,
                    ) + fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate))
                } else EnterTransition.None,
                exit = if (motionEnabled) {
                    androidx.compose.animation.shrinkVertically(
                        tween(Motion.PRESS, easing = Motion.Decelerate),
                        shrinkTowards = Alignment.Top,
                    ) + fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate))
                } else ExitTransition.None,
            ) {
                val langIndex = if (activeLang.startsWith("zh", ignoreCase = true)) 0 else 1
                val isGlassSheet = io.candy.tick.ui.common.isGlassSheetSurface()
                val thumbBg = when {
                    isGlassSheet -> scheme.onSurface.copy(alpha = if (isDark) 0.14f else 0.10f)
                    isDark -> scheme.surfaceContainerHigh
                    else -> scheme.surfaceContainer
                }
                TabRowWithContour(
                    tabs = listOf(
                        stringResource(R.string.inspect_lang_zh),
                        stringResource(R.string.inspect_lang_en),
                    ),
                    selectedTabIndex = langIndex,
                    onTabSelected = { idx ->
                        val next = if (idx == 0) "zh" else "en"
                        activeLang = next
                        onLanguageChange(next)
                    },
                    height = 40.dp,
                    cornerRadius = CandyRadius.Compact,
                    modifier = Modifier.squircleBorder(
                        width = CandyStroke.Hairline,
                        color = sheetCardBorderColor(),
                        cornerRadius = CandyRadius.Compact,
                    ),
                    colors = TabRowDefaults.tabRowColors(
                        backgroundColor = sheetCardColor(),
                        contentColor = scheme.onSurfaceContainerVariant,
                        selectedBackgroundColor = thumbBg,
                        selectedContentColor = scheme.onSurface,
                    ),
                )
            }

            val showBodyLoading = io.candy.tick.ui.common.rememberMinDwellBusy(busy = loading)
            AnimatedContent(
                targetState = showBodyLoading,
                transitionSpec = {
                    if (!motionEnabled) {
                        (EnterTransition.None togetherWith ExitTransition.None).using(
                            SizeTransform(clip = true) { _, _ -> snap() },
                        )
                    } else {
                        // 无空窗同步交叉淡化 + clip=true 裁切防溢出盖住下方 ELF 区块
                        val enter = fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate))
                        val exit = fadeOut(tween(Motion.MICRO, easing = Motion.Decelerate))
                        (enter togetherWith exit).using(
                            SizeTransform(clip = true) { _, _ -> tween(Motion.PHASE, easing = Motion.Decelerate) },
                        )
                    }
                },
                label = "libDetailLoadState",
            ) { isBodyLoading ->
            val localLabel = resolvedRule?.displayLabel(activeLang)?.takeIf { it.isNotBlank() }
            when {
                isBodyLoading -> {
                    SheetCard {
                        if (localLabel != null) {
                            LibDetailRow(stringResource(R.string.inspect_lib_field_label), localLabel, iconRes = R.drawable.ic_tag)
                            HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            LoadingDots(size = 13.dp, contentDescription = null)
                            Text(
                                text = stringResource(R.string.inspect_lib_loading_cloud),
                                style = MiuixTheme.textStyles.body2,
                                color = scheme.onSurfaceContainerVariant,
                            )
                        }
                    }
                }
                foundDetail != null -> {
                    val selectedEntry = remember(foundDetail, activeLang) {
                        val entries = foundDetail.entries
                        if (activeLang.startsWith("zh", ignoreCase = true)) {
                            entries.firstOrNull { it.locale.startsWith("zh", ignoreCase = true) }
                                ?: entries.firstOrNull()
                        } else {
                            entries.firstOrNull { it.locale.startsWith("en", ignoreCase = true) }
                                ?: entries.firstOrNull()
                        }
                    }
                    val bodyLocalLabel = resolvedRule?.displayLabel(activeLang)?.takeIf { it.isNotBlank() }
                    val displayContent = remember(selectedEntry, bodyLocalLabel) {
                        LibDetailDisplayContent(
                            label = selectedEntry?.label?.takeIf { it.isNotBlank() } ?: bodyLocalLabel,
                            devTeam = selectedEntry?.devTeam?.takeIf { it.isNotBlank() },
                            contributors = selectedEntry?.ruleContributors?.takeIf { it.isNotEmpty() }?.joinToString(", "),
                            description = selectedEntry?.description?.takeIf { it.isNotBlank() },
                            url = selectedEntry?.relativeUrl?.takeIf { it.isNotBlank() },
                        )
                    }
                    SheetCard {
                        AnimatedContent(
                            targetState = displayContent,
                            transitionSpec = {
                                if (!motionEnabled) {
                                    (EnterTransition.None togetherWith ExitTransition.None).using(
                                        SizeTransform(clip = true) { _, _ -> snap() },
                                    )
                                } else {
                                    // 无空窗同步交叉淡化：卡片正文绝不出现空白帧；内容完全一致时 targetState 相等，零触发不闪
                                    val enter = fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate))
                                    val exit = fadeOut(tween(Motion.MICRO, easing = Motion.Decelerate))
                                    (enter togetherWith exit).using(
                                        SizeTransform(clip = true) { _, _ -> tween(Motion.PHASE, easing = Motion.Decelerate) },
                                    )
                                }
                            },
                            label = "libDetailLangBody",
                        ) { content ->
                            val labelVal = content.label
                            val devTeamVal = content.devTeam
                            val contribVal = content.contributors
                            val descVal = content.description
                            val urlVal = content.url

                            Column(modifier = Modifier.fillMaxWidth()) {
                                var hasPrev = false
                                if (labelVal != null) {
                                    LibDetailRow(stringResource(R.string.inspect_lib_field_label), labelVal, iconRes = R.drawable.ic_tag)
                                    hasPrev = true
                                }
                                if (devTeamVal != null) {
                                    if (hasPrev) HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
                                    LibDetailRow(stringResource(R.string.inspect_lib_field_team), devTeamVal, iconRes = R.drawable.ic_package)
                                    hasPrev = true
                                }
                                if (contribVal != null) {
                                    if (hasPrev) HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
                                    LibDetailRow(stringResource(R.string.inspect_lib_field_contributors), contribVal, iconRes = R.drawable.ic_star)
                                    hasPrev = true
                                }
                                if (descVal != null) {
                                    if (hasPrev) HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
                                    LibDetailRow(stringResource(R.string.inspect_lib_field_desc), descVal, iconRes = R.drawable.ic_file)
                                    hasPrev = true
                                }
                                if (urlVal != null) {
                                    if (hasPrev) HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                io.candy.tick.util.runQuietly {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, Uri.parse(urlVal))
                                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                                    )
                                                }
                                            }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Icon(
                                            imageVector = ImageVector.vectorResource(R.drawable.ic_link),
                                            contentDescription = null,
                                            tint = scheme.onSurfaceContainerVariant,
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .size(18.dp),
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.inspect_lib_field_url),
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = scheme.onSurfaceContainerVariant,
                                            )
                                            Text(
                                                text = urlVal,
                                                style = MiuixTheme.textStyles.body2,
                                                color = scheme.primaryVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                fetchResult is CloudDetailFetchResult.Error -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SheetCard {
                            if (localLabel != null) {
                                LibDetailRow(stringResource(R.string.inspect_lib_field_label), localLabel, iconRes = R.drawable.ic_tag)
                                HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
                            }
                            LibDetailRow(
                                label = stringResource(R.string.inspect_lib_field_desc),
                                value = stringResource(R.string.inspect_lib_cloud_error_desc),
                                iconRes = R.drawable.ic_file,
                            )
                        }
                        SecondaryButton(
                            text = stringResource(R.string.inspect_lib_retry_btn),
                            onClick = { retryNonce++ },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                !hasLocalRulesDb -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SheetCard {
                            LibDetailRow(
                                label = stringResource(R.string.inspect_lib_field_desc),
                                value = stringResource(R.string.inspect_lib_no_rules_db_desc),
                                iconRes = R.drawable.ic_file,
                            )
                        }
                        PrimaryButton(
                            text = stringResource(R.string.inspect_lib_download_rules_btn),
                            busyText = if (isRulesSyncing) {
                                stringResource(R.string.inspect_lib_downloading_rules_btn)
                            } else {
                                null
                            },
                            onClick = {
                                scope.launch {
                                    val res = rulesUpdater.downloadLatest(repo)
                                    res.onSuccess { (_, count) ->
                                        feedback.showMessage(resources.getString(R.string.inspect_rules_updated_toast, count))
                                    }.onFailure { err ->
                                        feedback.showMessage(err.message ?: resources.getString(R.string.inspect_lib_cloud_error_desc))
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                else -> {
                    // 本地已安装规则库且云端确认 404（未收录自研/私有组件）：精简空字段，不摊 4 排占位 —
                    SheetCard {
                        if (localLabel != null) {
                            LibDetailRow(stringResource(R.string.inspect_lib_field_label), localLabel, iconRes = R.drawable.ic_tag)
                            HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
                        }
                        LibDetailRow(
                            label = stringResource(R.string.inspect_lib_field_desc),
                            value = stringResource(R.string.inspect_lib_no_cloud_desc),
                            iconRes = R.drawable.ic_file,
                        )
                    }
                }
            }
            } // end AnimatedContent

            // Native ELF Details section
            val elf = currentTarget.elfInfo
            if (elf != null && elf.isElf) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.inspect_elf_details),
                        style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurfaceContainerVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                    )
                    SheetCard {
                        LibDetailRow(stringResource(R.string.inspect_elf_class), elf.elfClassLabel)
                        HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
                        val alignStatus = stringResource(
                            if (elf.isElf16KbAligned) R.string.inspect_elf_page_16kb_ok else R.string.inspect_elf_page_16kb_fail,
                        )
                        LibDetailRow(
                            stringResource(R.string.inspect_elf_page_align),
                            "${elf.pageSizeLabel} ($alignStatus)",
                        )
                        if (elf.zipAlignment > 0L) {
                            HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
                            val zipStatus = stringResource(
                                if (elf.isZip16KbAligned) R.string.inspect_elf_page_16kb_ok else R.string.inspect_elf_page_16kb_fail,
                            )
                            LibDetailRow(
                                stringResource(R.string.inspect_elf_zip_align),
                                "${elf.zipAlignmentLabel} ($zipStatus)",
                            )
                        }
                        val stripped = elf.isStripped
                        if (stripped != null) {
                            HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
                            LibDetailRow(
                                stringResource(R.string.inspect_elf_stripped),
                                stringResource(
                                    if (stripped) R.string.inspect_elf_stripped_yes else R.string.inspect_elf_stripped_no,
                                ),
                            )
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
                        LibDetailRow(
                            "JNI_OnLoad",
                            stringResource(
                                if (elf.hasJniOnLoad) R.string.inspect_elf_jni_present else R.string.inspect_elf_jni_absent,
                            ),
                        )
                        if (elf.neededLibs.isNotEmpty()) {
                            HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
                            LibDetailRow(
                                "DT_NEEDED (${elf.neededLibs.size})",
                                elf.neededLibs.joinToString("\n"),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibDetailRow(
    label: String,
    value: String,
    iconRes: Int? = null,
) {
    val scheme = MiuixTheme.colorScheme
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = {},
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    copyTextWithFeedback(context, label, value)
                },
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (iconRes != null) {
            Icon(
                imageVector = ImageVector.vectorResource(iconRes),
                contentDescription = null,
                tint = scheme.onSurfaceContainerVariant,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onSurfaceContainerVariant,
            )
            Text(
                text = value,
                style = MiuixTheme.textStyles.body2,
                color = scheme.onSurface,
            )
        }
    }
}

/**
 * 「权限详情」浮层.
 */
@Composable
internal fun PermissionDetailSheet(
    permission: PermissionItem?,
    onDismiss: () -> Unit,
) {
    var displayedPermission by remember { mutableStateOf(permission) }
    if (permission != null) displayedPermission = permission
    val context = LocalContext.current
    val sysMeta = remember(displayedPermission?.name) {
        val name = displayedPermission?.name ?: return@remember null to null
        runCatching {
            val pm = context.packageManager
            val info = pm.getPermissionInfo(name, 0)
            val label = info.loadLabel(pm).toString().takeIf { it.isNotBlank() && it != name }
            val desc = info.loadDescription(pm)?.toString()?.takeIf { it.isNotBlank() }
            label to desc
        }.getOrDefault(null to null)
    }
    CandyDialog(
        show = permission != null,
        title = stringResource(R.string.inspect_permission_detail_title),
        onDismissRequest = onDismiss,
    ) {
        val item = displayedPermission ?: return@CandyDialog
        SheetCard {
            LibDetailRow(stringResource(R.string.inspect_permission_name), item.name)
            val (sysLabel, sysDesc) = sysMeta
            if (sysLabel != null) {
                HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
                LibDetailRow(stringResource(R.string.inspect_permission_label), sysLabel)
            }
            if (sysDesc != null) {
                HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
                LibDetailRow(stringResource(R.string.inspect_permission_desc), sysDesc)
            }
            HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
            LibDetailRow(
                stringResource(R.string.inspect_permission_granted),
                if (item.granted) {
                    stringResource(io.candy.tick.feature.inspect.R.string.inspect_yes)
                } else {
                    stringResource(io.candy.tick.feature.inspect.R.string.inspect_no)
                },
            )
            HorizontalDivider(Modifier.padding(horizontal = 14.dp), CandyStroke.Hairline, sheetDividerColor())
            LibDetailRow(stringResource(R.string.inspect_permission_level), permissionLevelLabel(item.protectionLevel))
        }
    }
}

@Composable
internal fun permissionLevelLabel(level: String): String = when (level) {
    "normal" -> stringResource(R.string.inspect_perm_level_normal)
    "dangerous" -> stringResource(R.string.inspect_perm_level_dangerous)
    "signature" -> stringResource(R.string.inspect_perm_level_signature)
    else -> stringResource(R.string.inspect_perm_level_other)
}

// ── Launch & System Intent Helpers ──

internal fun launchSpecificActivity(
    context: Context,
    act: LaunchActivityItem,
    feedback: FeedbackController? = null,
) {
    runCatching {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(act.packageName, act.className)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        val msg = context.getString(R.string.inspect_launch_failed)
        if (feedback != null) feedback.showMessage(msg) else Feedback.show(msg)
    }
}

private fun openSystemAppDetails(context: Context, packageName: String) {
    io.candy.tick.util.runQuietly {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

private fun shareAppSummary(context: Context, detail: AppDetailData) {
    val text = "${detail.label} (${detail.packageName})\n${detail.versionName} (${detail.versionCode})"
    io.candy.tick.util.runQuietly {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, detail.label))
    }
}

private fun queryExternalMarketApps(context: Context, packageName: String): List<ExternalHandlerApp> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName"))
    val resolved = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
    }.getOrDefault(emptyList())
    return resolved
        .filter { it.activityInfo != null && it.activityInfo.packageName != context.packageName }
        .distinctBy { it.activityInfo.packageName }
        .take(12)
        .map { ri ->
            ExternalHandlerApp(
                label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(ri.activityInfo.packageName),
                packageName = ri.activityInfo.packageName,
                className = ri.activityInfo.name,
            )
        }
}

private fun launchMarketActivity(context: Context, app: ExternalHandlerApp, targetPackage: String) {
    io.candy.tick.util.runQuietly {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$targetPackage")).apply {
            component = ComponentName(app.packageName, app.className)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
