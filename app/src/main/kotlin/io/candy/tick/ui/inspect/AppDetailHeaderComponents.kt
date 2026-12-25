package io.candy.tick.ui.inspect

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import io.candy.tick.ui.theme.CandyStroke

import androidx.compose.foundation.indication
import io.candy.tick.ui.common.compactTouchHeight

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.candy.tick.R
import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.AppDetailData
import io.candy.tick.inspect.FeatureBadge
import io.candy.tick.inspect.FeatureKind
import io.candy.tick.inspect.InspectPrefs
import io.candy.tick.inspect.LibSortMode
import io.candy.tick.inspect.NativeLibItem
import io.candy.tick.inspect.engine.androidVersionNameForApi
import io.candy.tick.inspect.engine.formatBytes
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.longPressCopy
import io.candy.tick.ui.common.SectionDivider
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.LocalDarkTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.VerticalDivider
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollHorizontal
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.pressable


@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppDetailIdentityCard(
    data: AppDetailData,
    prefs: InspectPrefs,
    motionEnabled: Boolean,
    onIconClick: () -> Unit,
    onFeatureClick: (FeatureBadge) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val iconInteraction = remember { MutableInteractionSource() }

    CandyCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CandySpacing.ScreenHorizontal)
            .padding(top = 4.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CandySpacing.CardPadding, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Unified 48dp/12dp Squircle app icon (matches IconDecodeCeiling = 48dp, zero upscaling)
                // 右下角极轻 16dp 圆形角标提示图标可点击打开「进一步操作」浮层
                Box(
                    modifier = Modifier
                        .then(if (motionEnabled) Modifier.pressable(iconInteraction, SinkFeedback()) else Modifier)
                        .clickable(
                            interactionSource = iconInteraction,
                            indication = null,
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.inspect_further_actions),
                            onClick = onIconClick,
                        ),
                ) {
                    PackageIconView(
                        packageName = data.packageName,
                        size = io.candy.tick.ui.common.AppIconSpec.CardSize,
                        corner = io.candy.tick.ui.common.AppIconSpec.CardCorner,
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(scheme.surfaceContainerHigh, CircleShape)
                            .border(CandyStroke.Hairline, scheme.outline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_more),
                            contentDescription = null,
                            tint = scheme.onSurfaceContainerVariant,
                            modifier = Modifier.size(10.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = data.label,
                            style = MiuixTheme.textStyles.title4,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .longPressCopy(
                                    label = stringResource(R.string.copy_label_app_name),
                                    value = data.label,
                                ),
                        )
                        val has32BitLibs = data.nativeLibsByDir.keys.any {
                            it in setOf("armeabi-v7a", "armeabi", "x86", "mips", "riscv32")
                        }
                        val has64BitLibs = data.nativeLibsByDir.keys.any {
                            it in setOf("arm64-v8a", "x86_64", "mips64", "riscv64")
                        }
                        val inactiveAbi = when {
                            AbiCode.is64Bit(data.abi) && has32BitLibs -> AbiCode.ARMV7
                            AbiCode.is32Bit(data.abi) && has64BitLibs -> AbiCode.ARMV8
                            else -> null
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AbiBadgeChip(abi = data.abi, tinted = prefs.tintAbiLabel)
                            if (inactiveAbi != null) {
                                AbiBadgeChip(
                                    abi = inactiveAbi,
                                    tinted = false,
                                    muted = true,
                                )
                            }
                        }
                    }
                    Text(
                        text = data.packageName,
                        style = io.candy.tick.ui.theme.MonoTokenStyle,
                        color = scheme.onSurfaceContainerVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.longPressCopy(
                            label = stringResource(R.string.copy_label_package_name),
                            value = data.packageName,
                        ),
                    )
                    val versionText = "${data.versionName} (${data.versionCode})"
                    Text(
                        text = versionText,
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceContainerVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.longPressCopy(
                            label = stringResource(R.string.copy_label_version),
                            value = versionText,
                        ),
                    )
                    val targetText = if (prefs.showAndroidVersion) {
                        "Target ${androidVersionNameForApi(data.targetSdk)}"
                    } else {
                        "Target ${data.targetSdk}"
                    }
                    val sizeText = data.packageSizeBytes.takeIf { it > 0L }
                        ?.let { formatBytes(it, prefs.snapshotUseIecUnit) }
                    val metaCopyText = if (sizeText != null) "$targetText · $sizeText" else targetText
                    FlowRow(
                        itemVerticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                        modifier = Modifier.longPressCopy(
                            label = stringResource(R.string.copy_label_version),
                            value = metaCopyText,
                        ),
                    ) {
                        Text(
                            text = targetText,
                            style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onSurfaceContainerVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (sizeText != null) {
                            Text(
                                text = sizeText,
                                style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                                color = scheme.onSurfaceContainerVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            if (data.features.isNotEmpty()) {
                SectionDivider()
                val featureScrollState = rememberScrollState()
                val hasFeatureOverflow by remember {
                    androidx.compose.runtime.derivedStateOf {
                        featureScrollState.maxValue in 1 until Int.MAX_VALUE
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            compositingStrategy = if (hasFeatureOverflow) {
                                CompositingStrategy.Offscreen
                            } else {
                                CompositingStrategy.Auto
                            }
                        }
                        .drawWithContent {
                            drawContent()
                            val max = featureScrollState.maxValue
                            if (max !in 1 until Int.MAX_VALUE) return@drawWithContent
                            val featherPx = 18.dp.toPx().coerceAtMost(size.width * 0.2f)
                            if (featherPx <= 0f) return@drawWithContent
                            val leftStrength = (featureScrollState.value / featherPx).coerceIn(0f, 1f)
                            val rightStrength = ((max - featureScrollState.value) / featherPx).coerceIn(0f, 1f)
                            if (leftStrength > 0.001f) {
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(Color.Black.copy(alpha = 1f - leftStrength), Color.Black),
                                        startX = 0f,
                                        endX = featherPx,
                                    ),
                                    topLeft = Offset.Zero,
                                    size = Size(featherPx, size.height),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                            if (rightStrength > 0.001f) {
                                val startX = size.width - featherPx
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(Color.Black, Color.Black.copy(alpha = 1f - rightStrength)),
                                        startX = startX,
                                        endX = size.width,
                                    ),
                                    topLeft = Offset(startX, 0f),
                                    size = Size(featherPx, size.height),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        }
                        .overScrollHorizontal(isEnabled = { motionEnabled })
                        .scrollEndHaptic()
                        .horizontalScroll(featureScrollState, overscrollEffect = null),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    data.features.forEach { badge ->
                        androidx.compose.runtime.key(badge.kind, badge.cloudRuleId ?: badge.title) {
                            FeaturePillChip(
                                badge = badge,
                                motionEnabled = motionEnabled,
                                onClick = { onFeatureClick(badge) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FeaturePillChip(
    badge: FeatureBadge,
    motionEnabled: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val (iconRes, label, bg, fg) = when (badge.kind) {
        FeatureKind.APP_INFO -> Quad(
            R.drawable.ic_info,
            stringResource(io.candy.tick.feature.inspect.R.string.inspect_app_info_title),
            scheme.surfaceContainerHigh,
            scheme.onSurface,
        )
        FeatureKind.INSTALL_SOURCE -> Quad(
            R.drawable.ic_download,
            stringResource(R.string.inspect_tab_install_source_short),
            scheme.surfaceContainerHigh,
            scheme.onSurface,
        )
        FeatureKind.PAGE_SIZE_16KB -> {
            val aligned = badge.isPositive != false
            Quad(
                R.drawable.ic_check_circle,
                "16 KB",
                if (aligned) semantic.successContainer else semantic.warningContainer,
                if (aligned) semantic.success else semantic.warning,
            )
        }
        FeatureKind.KOTLIN -> Quad(R.drawable.ic_tag, "Kotlin", scheme.surfaceContainerHigh, scheme.onSurface)
        FeatureKind.COMPOSE -> Quad(R.drawable.ic_star, "Compose", scheme.surfaceContainerHigh, scheme.onSurface)
        FeatureKind.AGP -> Quad(R.drawable.ic_package, "AGP", scheme.surfaceContainerHigh, scheme.onSurface)
        FeatureKind.SPLIT_APKS -> Quad(R.drawable.ic_inspect, "Split", scheme.surfaceContainerHigh, scheme.onSurface)
        FeatureKind.XPOSED -> Quad(R.drawable.ic_shield, "Xposed", semantic.warningContainer, semantic.warning)
        FeatureKind.PLAY_SIGNING -> Quad(R.drawable.ic_lock, "Play", scheme.surfaceContainerHigh, scheme.onSurface)
        FeatureKind.PWA -> Quad(R.drawable.ic_globe, "PWA", scheme.surfaceContainerHigh, scheme.onSurface)
        FeatureKind.CLOUD_RULE -> {
            val ruleIcon = when {
                badge.cloudRuleId?.startsWith("official.itgsa") == true -> R.drawable.ic_shield
                badge.cloudRuleId == "official.flutter" -> R.drawable.ic_star
                badge.cloudRuleId == "official.adaptive-icon" -> R.drawable.ic_inspect
                badge.cloudRuleId == "official.predictive-back-gesture" -> R.drawable.ic_chevron_right
                badge.cloudRuleId == "official.live-update-notification" -> R.drawable.ic_info
                else -> R.drawable.ic_tag
            }
            Quad(
                ruleIcon,
                badge.chipLabel?.takeIf { it.isNotBlank() } ?: badge.title,
                scheme.surfaceContainerHigh,
                scheme.onSurface,
            )
        }
    }

    Box(
        modifier = Modifier
            .compactTouchHeight(28.dp)
            .heightIn(min = 48.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .then(if (motionEnabled) Modifier.pressable(interactionSource, SinkFeedback()) else Modifier)
                .squircleSurface(color = bg, cornerRadius = CandyRadius.Inner)
                .squircleClip(CandyRadius.Inner)
                .indication(interactionSource, LocalIndication.current)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(iconRes),
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
                color = fg,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun DetailSubToolbar(
    currentTab: DetailTab,
    nativeDirs: List<String>,
    selectedNativeDir: String,
    nativeLibsByDir: Map<String, List<NativeLibItem>>,
    itemCount: Int,
    libSortMode: LibSortMode,
    sortAscending: Boolean,
    motionEnabled: Boolean,
    onSelectNativeDir: (String) -> Unit,
    onSortClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val sortInteraction = remember { MutableInteractionSource() }
    val showNativeSegmented = currentTab == DetailTab.NATIVE && nativeDirs.size > 1
    val abiScrollState = rememberScrollState()
    // ScrollState.maxValue 首次测量前默认为 Int.MAX_VALUE，排除哨兵值避免首帧闪烁；
    // 羽化与离屏层条件保持同源，不绑 showNativeSegmented，确保切走标签淡出期间不断层发黑也不硬裁切
    val hasHorizontalOverflow = abiScrollState.maxValue in 1 until Int.MAX_VALUE

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CandySpacing.ScreenHorizontal, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左侧统一显示「共 X 项」（原生库下对应当前选中 ABI 目录项数）
        Text(
            text = androidx.compose.ui.res.pluralStringResource(R.plurals.inspect_detail_item_count, itemCount, itemCount),
            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
            color = scheme.onSurfaceContainerVariant,
            maxLines = 1,
            softWrap = false,
        )

        // 中间弹性区：多 ABI 时右对齐紧贴排序钮；放得下时零修饰，溢出时启用动态双侧透明羽化 + 同歩淡出的微分割线
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterEnd,
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = showNativeSegmented,
                enter = if (motionEnabled) fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) else EnterTransition.None,
                exit = if (motionEnabled) fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate)) else ExitTransition.None,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .graphicsLayer {
                                compositingStrategy = if (hasHorizontalOverflow) {
                                    CompositingStrategy.Offscreen
                                } else {
                                    CompositingStrategy.Auto
                                }
                            }
                            .drawWithContent {
                                drawContent()
                                val max = abiScrollState.maxValue
                                if (max !in 1 until Int.MAX_VALUE) return@drawWithContent
                                val featherPx = 16.dp.toPx().coerceAtMost(size.width * 0.25f)
                                if (featherPx <= 0f) return@drawWithContent
                                val leftStrength = (abiScrollState.value / featherPx).coerceIn(0f, 1f)
                                val rightStrength = ((max - abiScrollState.value) / featherPx).coerceIn(0f, 1f)
                                if (leftStrength > 0.001f) {
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(
                                                Color.Black.copy(alpha = 1f - leftStrength),
                                                Color.Black,
                                            ),
                                            startX = 0f,
                                            endX = featherPx,
                                        ),
                                        topLeft = Offset.Zero,
                                        size = Size(featherPx, size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                                if (rightStrength > 0.001f) {
                                    val startX = size.width - featherPx
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(
                                                Color.Black,
                                                Color.Black.copy(alpha = 1f - rightStrength),
                                            ),
                                            startX = startX,
                                            endX = size.width,
                                        ),
                                        topLeft = Offset(startX, 0f),
                                        size = Size(featherPx, size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                            }
                            .overScrollHorizontal(isEnabled = { motionEnabled })
                            .scrollEndHaptic()
                            .horizontalScroll(abiScrollState, overscrollEffect = null),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        nativeDirs.forEach { dir ->
                            SoftCapsuleChip(
                                text = dir,
                                selected = selectedNativeDir == dir,
                                onClick = { onSelectNativeDir(dir) },
                            )
                        }
                    }
                    if (hasHorizontalOverflow) {
                        val isDark = io.candy.tick.ui.theme.LocalDarkTheme.current
                        VerticalDivider(
                            modifier = Modifier.height(16.dp),
                            thickness = 1.dp,
                            color = scheme.onSurface.copy(alpha = if (isDark) 0.22f else 0.18f),
                        )
                    }
                }
            }
        }

        // 右侧排序胶囊：始终占位防切换 ABI 时横向跳动；仅 ≤1 项时置灰禁用
        val canSort = itemCount > 1
        val sortAlpha by animateFloatAsState(
            targetValue = if (canSort) 1f else 0.42f,
            animationSpec = if (motionEnabled) tween(Motion.MICRO, easing = Motion.Decelerate) else snap(),
            label = "detailSortAlpha",
        )
        val sortLabel = stringResource(
            if (libSortMode == LibSortMode.SIZE && currentTab == DetailTab.NATIVE) {
                R.string.inspect_sort_short_size
            } else {
                R.string.inspect_sort_short_name
            },
        )
        val sortDirLabel = stringResource(if (sortAscending) R.string.sort_ascending else R.string.sort_descending)
        val sortA11y = "${stringResource(R.string.sort_title)}: $sortLabel, $sortDirLabel"
        Box(
            modifier = Modifier
                .compactTouchHeight(34.dp)
                .heightIn(min = 48.dp)
                .semantics(mergeDescendants = true) { contentDescription = sortA11y }
                .clickable(
                    enabled = canSort,
                    interactionSource = sortInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onSortClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = 34.dp)
                    .graphicsLayer { alpha = sortAlpha }
                    .then(if (motionEnabled && canSort) Modifier.pressable(sortInteraction, SinkFeedback()) else Modifier)
                    .squircleSurface(color = scheme.surfaceContainerHigh, cornerRadius = CandyRadius.Pill)
                    .squircleClip(CandyRadius.Pill)
                    .indication(sortInteraction, LocalIndication.current)
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_sort),
                        contentDescription = null,
                        tint = scheme.onSurfaceContainerVariant,
                        modifier = Modifier
                            .size(13.dp)
                            .graphicsLayer { rotationX = if (sortAscending) 180f else 0f },
                    )
                    Text(
                        text = sortLabel,
                        style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onSurfaceContainerVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun <K> SortTransitionListHost(
    sortKey: K,
    itemCount: Int,
    motionEnabled: Boolean,
    defaultListState: LazyListState,
    onActiveListStateChanged: (LazyListState) -> Unit,
    content: @Composable (K, LazyListState) -> Unit,
) {
    if (itemCount <= 24 || !motionEnabled) {
        LaunchedEffect(defaultListState) { onActiveListStateChanged(defaultListState) }
        var initialized by remember { mutableStateOf(false) }
        LaunchedEffect(sortKey) {
            if (!initialized) {
                initialized = true
            } else if (
                defaultListState.firstVisibleItemIndex > 0 ||
                defaultListState.firstVisibleItemScrollOffset > 0
            ) {
                // 避免在已在顶部时调用 scrollToItem(0) 触发 LazyLayoutItemAnimator.reset() 杀掉 animateItem 滑移动效
                if (motionEnabled) {
                    defaultListState.animateScrollToItem(0)
                } else {
                    defaultListState.scrollToItem(0)
                }
            }
        }
        content(sortKey, defaultListState)
    } else {
        AnimatedContent(
            targetState = sortKey,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate)) togetherWith
                    fadeOut(tween(Motion.MICRO, easing = Motion.Decelerate))
            },
            label = "longListSortCrossfade",
        ) { activeKey ->
            val state = remember { LazyListState() }
            LaunchedEffect(state) { onActiveListStateChanged(state) }
            content(activeKey, state)
        }
    }
}

internal fun <T> List<T>.withUniqueKeys(baseKey: (T) -> String): List<Pair<String, T>> {
    val counts = HashMap<String, Int>(size)
    return map { item ->
        val raw = baseKey(item)
        val seen = counts[raw] ?: 0
        counts[raw] = seen + 1
        val unique = if (seen == 0) raw else "$raw#$seen"
        unique to item
    }
}

internal data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
internal fun RuleBadgeWithShield(label: String) {
    val scheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .widthIn(max = 148.dp)
            .squircleSurface(color = scheme.surfaceContainerHigh, cornerRadius = CandyRadius.Pill)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_shield),
            contentDescription = null,
            tint = scheme.primaryVariant,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
