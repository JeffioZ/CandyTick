package io.candy.tick.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.engine.AlignmentDelta
import io.candy.tick.inspect.engine.AppInspector
import io.candy.tick.inspect.engine.PreInstallDiffEngine
import io.candy.tick.inspect.engine.PreInstallDiffReport
import io.candy.tick.inspect.engine.PreInstallRisk
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.MonoTokenStyle
import io.candy.tick.util.CountFormat
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

private sealed interface PreInstallDiffState {
    data object Grace : PreInstallDiffState
    data object Loading : PreInstallDiffState
    data class Ready(val report: PreInstallDiffReport) : PreInstallDiffState
    data object Unavailable : PreInstallDiffState
}

private const val PRE_INSTALL_LOADING_GRACE_MS = 120L
private const val PRE_INSTALL_LOADING_MIN_DWELL_MS = 380L

/**
 * 安装前「X 光体检」共享卡片：
 * 静态比对已安装版本与待安装本地 APK（支持单包与 Split APKs），
 * 展示新增敏感权限、已知第三方 SDK、体积增量、架构与 16KB 页对齐变化。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PreInstallDiffCard(
    packageName: String? = null,
    apkFiles: List<File>,
    appInspector: AppInspector,
    inSheet: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val validFiles = remember(apkFiles) {
        apkFiles.filter { it.isFile && it.name.endsWith(".apk", ignoreCase = true) }
    }
    if (validFiles.isEmpty()) return

    val fileKey = remember(validFiles) {
        validFiles.joinToString("|") { "${it.absolutePath}:${it.lastModified()}:${it.length()}" }
    }
    val motion = rememberMotionEnabled()
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val activeLocale = LocalLocale.current.platformLocale
    val isZh = activeLocale.language.startsWith("zh", ignoreCase = true)

    var state by remember(packageName, fileKey) {
        mutableStateOf<PreInstallDiffState>(PreInstallDiffState.Grace)
    }
    var expanded by remember(packageName, fileKey) {
        mutableStateOf(false)
    }
    var permsExpanded by remember(packageName, fileKey) {
        mutableStateOf(false)
    }
    var sdksExpanded by remember(packageName, fileKey) {
        mutableStateOf(false)
    }

    LaunchedEffect(packageName, fileKey) {
        state = PreInstallDiffState.Grace
        var loadingShownAt = 0L
        val graceJob = launch {
            delay(PRE_INSTALL_LOADING_GRACE_MS)
            if (state is PreInstallDiffState.Grace) {
                loadingShownAt = System.currentTimeMillis()
                state = PreInstallDiffState.Loading
            }
        }
        val report = try {
            coroutineScope {
                val candidate = appInspector.inspectLocalApkFiles(validFiles, includeDex = false)
                    ?: return@coroutineScope null
                // 优先用待装 APK 自身包名反查已安装版本，避免下载异包名变体（如 FOSS/Nightly）时错比旧包
                val targetPkg = candidate.packageName.takeIf { it.isNotBlank() }
                    ?: packageName?.takeIf { it.isNotBlank() }
                val installed = targetPkg?.let { appInspector.inspectInstalledApp(it) }
                if (installed != null) {
                    PreInstallDiffEngine.compare(installed, candidate)
                } else {
                    PreInstallDiffEngine.inspectFirstInstall(candidate)
                }
            }
        } catch (ce: CancellationException) {
            graceJob.cancel()
            throw ce
        } catch (_: Exception) {
            null
        } finally {
            graceJob.cancel()
        }
        if (motion && loadingShownAt > 0L) {
            val dwellElapsed = System.currentTimeMillis() - loadingShownAt
            if (dwellElapsed < PRE_INSTALL_LOADING_MIN_DWELL_MS) {
                delay(PRE_INSTALL_LOADING_MIN_DWELL_MS - dwellElapsed)
            }
        }
        if (report == null) {
            state = PreInstallDiffState.Unavailable
        } else {
            expanded = report.risk == PreInstallRisk.CAUTION
            state = PreInstallDiffState.Ready(report)
        }
    }

    if (state is PreInstallDiffState.Unavailable || state is PreInstallDiffState.Grace) return

    val cardContent: @Composable () -> Unit = {
        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = {
                val spec = if (motion) {
                    fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate)) togetherWith
                        fadeOut(tween(Motion.PRESS))
                } else {
                    EnterTransition.None togetherWith ExitTransition.None
                }
                spec.using(
                    SizeTransform(clip = false) { _, _ ->
                        if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap()
                    },
                )
            },
            label = "preInstallDiffState",
        ) { cur ->
            when (cur) {
                PreInstallDiffState.Grace,
                PreInstallDiffState.Unavailable -> Unit

                PreInstallDiffState.Loading -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LoadingDots()
                    Text(
                        text = stringResource(R.string.pre_install_diff_scanning),
                        style = MiuixTheme.textStyles.body2,
                        color = scheme.onSurfaceContainerVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                is PreInstallDiffState.Ready -> {
                    val report = cur.report
                    val dark = LocalDarkTheme.current
                    val neutralPillBg = scheme.onSurface.copy(alpha = if (dark) 0.08f else 0.06f)
                    val neutralPillBorder = scheme.onSurface.copy(alpha = if (dark) 0.16f else 0.12f)
                    val neutralPillFg = scheme.onSurfaceContainer
                    val (accentFg, accentBg, badgeLabel) = when (report.risk) {
                        PreInstallRisk.CAUTION -> Triple(
                            semantic.warning,
                            semantic.warningContainer,
                            stringResource(R.string.pre_install_diff_risk_caution),
                        )
                        PreInstallRisk.NOTICE -> Triple(
                            semantic.info,
                            semantic.infoContainer,
                            stringResource(
                                if (report.isFirstInstall) R.string.pre_install_diff_risk_first_notice
                                else R.string.pre_install_diff_risk_notice,
                            ),
                        )
                        PreInstallRisk.CLEAN -> Triple(
                            semantic.success,
                            semantic.successContainer,
                            stringResource(
                                if (report.isFirstInstall) R.string.pre_install_diff_risk_first_clean
                                else R.string.pre_install_diff_risk_clean,
                            ),
                        )
                    }
                    val chevronRotation by animateFloatAsState(
                        targetValue = if (expanded) 180f else 0f,
                        animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else snap(),
                        label = "preInstallDiffChevron",
                    )

                    val expandStateDesc = stringResource(
                        if (expanded) R.string.pre_install_diff_collapse_list
                        else R.string.release_summary_expand,
                    )
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { stateDescription = expandStateDesc }
                                .clickable(role = Role.Button) { expanded = !expanded }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (report.isFirstInstall) R.string.pre_install_diff_title_first
                                            else R.string.pre_install_diff_title,
                                        ),
                                        style = MiuixTheme.textStyles.headline2,
                                        color = scheme.onSurfaceContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    DiffPill(text = badgeLabel, bg = accentBg, fg = accentFg)
                                }
                                Text(
                                    text = buildSummaryLine(report),
                                    style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                                    color = if (report.risk == PreInstallRisk.CAUTION) accentFg else scheme.onSurfaceContainerVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_down),
                                contentDescription = null,
                                tint = scheme.onBackgroundVariant,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer { rotationZ = chevronRotation },
                            )
                        }

                        CandyExpandableVisibility(
                            visible = expanded,
                            motionEnabled = motion,
                            label = "preInstallDiffDetails",
                        ) {
                            val divider = sheetDividerColor()
                            Column(modifier = Modifier.fillMaxWidth()) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    thickness = CandyStroke.Hairline,
                                    color = divider,
                                )

                                // 1. 新增敏感权限
                                if (report.addedSensitivePermissions.isNotEmpty()) {
                                    val hasMorePerms = report.addedSensitivePermissions.size > 5
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(
                                                start = 16.dp,
                                                end = 16.dp,
                                                top = 10.dp,
                                                bottom = if (hasMorePerms) 4.dp else 10.dp,
                                            ),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    if (report.isFirstInstall) R.string.pre_install_diff_section_perms_first
                                                    else R.string.pre_install_diff_section_perms,
                                                ),
                                                style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                                                color = scheme.onSurfaceContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            DiffPill(
                                                text = if (report.isFirstInstall) "${report.addedSensitivePermissions.size}" else "+${report.addedSensitivePermissions.size}",
                                                bg = if (report.isFirstInstall && report.risk != PreInstallRisk.CAUTION) semantic.warningContainer else semantic.errorContainer,
                                                fg = if (report.isFirstInstall && report.risk != PreInstallRisk.CAUTION) semantic.warning else semantic.error,
                                            )
                                        }
                                        val shownPerms = if (permsExpanded) {
                                            report.addedSensitivePermissions
                                        } else {
                                            report.addedSensitivePermissions.take(5)
                                        }
                                        shownPerms.forEach { perm ->
                                            Text(
                                                text = perm.name.removePrefix("android.permission."),
                                                style = MonoTokenStyle,
                                                color = scheme.onSurfaceContainerVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (hasMorePerms) {
                                            Box(
                                                modifier = Modifier
                                                    .offset(x = -TextActionInset)
                                                    .squircleClip(CandyRadius.Compact)
                                                    .clickable(role = Role.Button) { permsExpanded = !permsExpanded }
                                                    .padding(horizontal = TextActionInset, vertical = 6.dp),
                                                contentAlignment = Alignment.CenterStart,
                                            ) {
                                                Text(
                                                    text = if (permsExpanded) {
                                                        stringResource(R.string.pre_install_diff_collapse_list)
                                                    } else {
                                                        stringResource(
                                                            R.string.pre_install_diff_more_count,
                                                            report.addedSensitivePermissions.size - 5,
                                                        )
                                                    },
                                                    style = MiuixTheme.textStyles.footnote1,
                                                    color = scheme.primaryVariant,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                            }
                                        }
                                    }
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        thickness = CandyStroke.Hairline,
                                        color = divider,
                                    )
                                }

                                // 2. 新增已知第三方 SDK
                                if (report.addedSdks.isNotEmpty()) {
                                    val hasMoreSdks = report.addedSdks.size > 5
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(
                                                start = 16.dp,
                                                end = 16.dp,
                                                top = 10.dp,
                                                bottom = if (hasMoreSdks) 4.dp else 10.dp,
                                            ),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    if (report.isFirstInstall) R.string.pre_install_diff_section_sdks_first
                                                    else R.string.pre_install_diff_section_sdks,
                                                ),
                                                style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                                                color = scheme.onSurfaceContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            DiffPill(
                                                text = if (report.isFirstInstall) "${report.addedSdks.size}" else "+${report.addedSdks.size}",
                                                bg = semantic.warningContainer,
                                                fg = semantic.warning,
                                            )
                                        }
                                        val shownSdks = if (sdksExpanded) {
                                            report.addedSdks
                                        } else {
                                            report.addedSdks.take(5)
                                        }
                                        shownSdks.forEach { sdk ->
                                            val displayLabel = if (isZh) sdk.label else sdk.labelEn
                                            Text(
                                                text = displayLabel,
                                                style = MiuixTheme.textStyles.body2,
                                                color = scheme.onSurfaceContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (hasMoreSdks) {
                                            Box(
                                                modifier = Modifier
                                                    .offset(x = -TextActionInset)
                                                    .squircleClip(CandyRadius.Compact)
                                                    .clickable(role = Role.Button) { sdksExpanded = !sdksExpanded }
                                                    .padding(horizontal = TextActionInset, vertical = 6.dp),
                                                contentAlignment = Alignment.CenterStart,
                                            ) {
                                                Text(
                                                    text = if (sdksExpanded) {
                                                        stringResource(R.string.pre_install_diff_collapse_list)
                                                    } else {
                                                        stringResource(
                                                            R.string.pre_install_diff_more_count,
                                                            report.addedSdks.size - 5,
                                                        )
                                                    },
                                                    style = MiuixTheme.textStyles.footnote1,
                                                    color = scheme.primaryVariant,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                            }
                                        }
                                    }
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        thickness = CandyStroke.Hairline,
                                        color = divider,
                                    )
                                }

                                // 3. 包体变化 / 首装体积（严格语义块，数字与单位绝不折断）
                                val showDiffSize = !report.isFirstInstall && report.installedSizeBytes > 0L && report.candidateSizeBytes > 0L
                                val showFirstSize = report.isFirstInstall && report.candidateSizeBytes > 0L
                                if (showDiffSize || showFirstSize) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.pre_install_diff_size),
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = scheme.onSurfaceContainerVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                            itemVerticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (showFirstSize) {
                                                Text(
                                                    text = CountFormat.formatBytes(report.candidateSizeBytes),
                                                    style = MonoTokenStyle,
                                                    color = scheme.onSurfaceContainer,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                            } else if (report.sizeDeltaBytes == 0L) {
                                                Text(
                                                    text = CountFormat.formatBytes(report.candidateSizeBytes),
                                                    style = MonoTokenStyle,
                                                    color = scheme.onSurfaceContainer,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                                DiffPill(
                                                    text = stringResource(R.string.pre_install_diff_size_unchanged),
                                                    bg = neutralPillBg,
                                                    fg = neutralPillFg,
                                                    borderColor = neutralPillBorder,
                                                )
                                            } else {
                                                Text(
                                                    text = CountFormat.formatBytes(report.installedSizeBytes),
                                                    style = MonoTokenStyle,
                                                    color = scheme.onSurfaceContainer,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                                Text(
                                                    text = "→",
                                                    style = MiuixTheme.textStyles.footnote1,
                                                    color = scheme.onBackgroundVariant,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                                Text(
                                                    text = CountFormat.formatBytes(report.candidateSizeBytes),
                                                    style = MonoTokenStyle,
                                                    color = scheme.onSurfaceContainer,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                                val sign = if (report.sizeDeltaBytes > 0L) "+" else "-"
                                                val deltaStr = "$sign${CountFormat.formatBytes(kotlin.math.abs(report.sizeDeltaBytes))}"
                                                val (dBg, dFg, dBorder) = when {
                                                    report.sizeDeltaBytes >= PreInstallDiffReport.LARGE_SIZE_INCREASE_BYTES ->
                                                        Triple(semantic.warningContainer, semantic.warning, semantic.warning.copy(alpha = 0.24f))
                                                    report.sizeDeltaBytes < 0L ->
                                                        Triple(semantic.successContainer, semantic.success, semantic.success.copy(alpha = 0.24f))
                                                    else -> Triple(neutralPillBg, neutralPillFg, neutralPillBorder)
                                                }
                                                DiffPill(text = deltaStr, bg = dBg, fg = dFg, borderColor = dBorder)
                                            }
                                        }
                                    }
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        thickness = CandyStroke.Hairline,
                                        color = divider,
                                    )
                                }

                                // 4. 应用架构与 16KB 页对齐（独立单行，绝不与目标版本挤成两行）
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.pre_install_diff_abi_align),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = scheme.onSurfaceContainerVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        itemVerticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = AbiCode.label(report.candidateAbi),
                                            style = MonoTokenStyle,
                                            color = if (report.abiDowngradedTo32Bit || (report.isFirstInstall && AbiCode.is32Bit(report.candidateAbi))) {
                                                semantic.error
                                            } else {
                                                scheme.onSurfaceContainer
                                            },
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                        when (report.alignmentDelta) {
                                            AlignmentDelta.ADDED -> DiffPill(
                                                text = stringResource(R.string.pre_install_diff_16kb_added),
                                                bg = semantic.successContainer,
                                                fg = semantic.success,
                                            )
                                            AlignmentDelta.LOST -> DiffPill(
                                                text = stringResource(R.string.pre_install_diff_16kb_lost),
                                                bg = semantic.errorContainer,
                                                fg = semantic.error,
                                            )
                                            AlignmentDelta.ALIGNED -> DiffPill(
                                                text = stringResource(
                                                    if (report.isFirstInstall) R.string.pre_install_diff_16kb_aligned_first
                                                    else R.string.pre_install_diff_16kb_aligned,
                                                ),
                                                bg = neutralPillBg,
                                                fg = neutralPillFg,
                                                borderColor = neutralPillBorder,
                                            )
                                            AlignmentDelta.UNALIGNED -> if (report.isFirstInstall) {
                                                DiffPill(
                                                    text = stringResource(R.string.pre_install_diff_16kb_unaligned),
                                                    bg = semantic.warningContainer,
                                                    fg = semantic.warning,
                                                )
                                            }
                                            else -> Unit
                                        }
                                    }
                                }

                                // 5. 目标版本（首装或版本变化时单独成行，左右清晰对齐）
                                val showFirstTarget = report.isFirstInstall && report.candidateTargetSdk > 0
                                val showDiffTarget = !report.isFirstInstall &&
                                    report.installedTargetSdk > 0 &&
                                    report.candidateTargetSdk > 0 &&
                                    report.candidateTargetSdk != report.installedTargetSdk
                                if (showFirstTarget || showDiffTarget) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        thickness = CandyStroke.Hairline,
                                        color = divider,
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.pre_install_diff_target_api),
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = scheme.onSurfaceContainerVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        if (showFirstTarget) {
                                            Text(
                                                text = "API ${report.candidateTargetSdk}",
                                                style = MonoTokenStyle,
                                                color = scheme.onSurfaceContainer,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        } else {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                                itemVerticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = "API ${report.installedTargetSdk}",
                                                    style = MonoTokenStyle,
                                                    color = scheme.onSurfaceContainer,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                                Text(
                                                    text = "→",
                                                    style = MiuixTheme.textStyles.footnote1,
                                                    color = scheme.onBackgroundVariant,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                                Text(
                                                    text = "API ${report.candidateTargetSdk}",
                                                    style = MonoTokenStyle,
                                                    color = if (report.candidateTargetSdk < report.installedTargetSdk) {
                                                        semantic.warning
                                                    } else {
                                                        scheme.onSurfaceContainer
                                                    },
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    thickness = CandyStroke.Hairline,
                                    color = divider,
                                )

                                // 静态扫描边界说明
                                Text(
                                    text = stringResource(
                                        if (report.isFirstInstall) R.string.pre_install_diff_footnote_first
                                        else R.string.pre_install_diff_footnote,
                                    ),
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = scheme.onBackgroundVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val containerModifier = modifier.fillMaxWidth()
    if (inSheet) {
        SheetCard(modifier = containerModifier) { cardContent() }
    } else {
        Box(
            modifier = containerModifier
                .squircleSurface(
                    color = scheme.surfaceContainerHigh,
                    cornerRadius = CandyRadius.Inner,
                )
                .squircleBorder(
                    width = CandyStroke.Hairline,
                    color = sheetDividerColor(),
                    cornerRadius = CandyRadius.Inner,
                ),
        ) {
            cardContent()
        }
    }
}

@Composable
private fun buildSummaryLine(report: PreInstallDiffReport): String {
    val parts = ArrayList<String>(5)
    if (report.isFirstInstall) {
        if (report.addedSensitivePermissions.isNotEmpty()) {
            parts += pluralStringResource(
                R.plurals.pre_install_diff_summary_perms_first,
                report.addedSensitivePermissions.size,
                report.addedSensitivePermissions.size,
            )
        }
        if (report.addedSdks.isNotEmpty()) {
            parts += pluralStringResource(
                R.plurals.pre_install_diff_summary_sdks_first,
                report.addedSdks.size,
                report.addedSdks.size,
            )
        }
        if (AbiCode.is32Bit(report.candidateAbi)) {
            parts += stringResource(R.string.pre_install_diff_summary_32bit_only)
        }
        if (report.alignmentDelta == AlignmentDelta.UNALIGNED) {
            parts += stringResource(R.string.pre_install_diff_16kb_unaligned)
        }
        if (parts.isEmpty()) {
            return stringResource(R.string.pre_install_diff_summary_first_clean)
        }
        return parts.joinToString(" · ")
    }
    if (report.addedSensitivePermissions.isNotEmpty()) {
        parts += stringResource(R.string.pre_install_diff_summary_perms, report.addedSensitivePermissions.size)
    }
    if (report.addedSdks.isNotEmpty()) {
        parts += stringResource(R.string.pre_install_diff_summary_sdks, report.addedSdks.size)
    }
    if (report.abiDowngradedTo32Bit) {
        parts += stringResource(R.string.pre_install_diff_summary_32bit)
    }
    if (report.alignmentDelta == AlignmentDelta.LOST) {
        parts += stringResource(R.string.pre_install_diff_16kb_lost)
    } else if (report.alignmentDelta == AlignmentDelta.ADDED) {
        parts += stringResource(R.string.pre_install_diff_16kb_added)
    }
    if (report.sizeDeltaBytes >= PreInstallDiffReport.LARGE_SIZE_INCREASE_BYTES) {
        parts += "+${CountFormat.formatBytes(report.sizeDeltaBytes)}"
    }
    if (report.installedTargetSdk > 0 &&
        report.candidateTargetSdk > 0 &&
        report.candidateTargetSdk < report.installedTargetSdk
    ) {
        parts += "API ${report.installedTargetSdk} → ${report.candidateTargetSdk}"
    }
    if (parts.isEmpty()) {
        return stringResource(R.string.pre_install_diff_summary_clean)
    }
    return parts.joinToString(" · ")
}

@Composable
private fun DiffPill(
    text: String,
    bg: Color,
    fg: Color,
    borderColor: Color = fg.copy(alpha = 0.24f),
) {
    Box(
        modifier = Modifier
            .squircleSurface(color = bg, cornerRadius = CandyRadius.Pill)
            .squircleBorder(width = CandyStroke.Hairline, color = borderColor, cornerRadius = CandyRadius.Pill)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
            color = fg,
            maxLines = 1,
            softWrap = false,
        )
    }
}
