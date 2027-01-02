package io.candy.tick.ui.detail

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.data.translation.ApkCrossCheckStatus
import io.candy.tick.data.translation.ReleaseSummaryEngine
import io.candy.tick.data.translation.ReleaseSummaryReport
import io.candy.tick.data.translation.ReleaseSummaryResult
import io.candy.tick.data.translation.ReleaseSummarySpan
import io.candy.tick.inspect.engine.PreInstallDiffEngine
import io.candy.tick.inspect.engine.PreInstallDiffReport
import io.candy.tick.ui.common.CandyExpandableVisibility
import io.candy.tick.ui.common.LoadingDots
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.TextActionInset
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.MonoTokenStyle
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val MIN_SUMMARY_DWELL_MS = 380L

/**
 * Releases 页签顶部的「跨版本速读」卡片（方案 3）：
 * - 复用自有 OpenAI 兼容 API（与页面翻译共享密钥与模型配置）；
 * - 汇总已装版本至最新版（或最近若干版本）的发布说明，按「破坏性变更 / 新增功能 / 重要修复」结构化输出；
 * - 若存在已下载的待装 APK，支持开启「对照安装包体检」，联动本地静态体检结果交叉核对。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReleaseSummaryCard(
    repoSlug: String,
    span: ReleaseSummarySpan,
    hasTranslationKey: Boolean,
    targetLang: String,
    retainedApkFile: File?,
    linkedPackage: String?,
    onOpenTranslationSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = context.applicationContext as CandyTickApp
    val scope = rememberCoroutineScope()
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val motion = rememberMotionEnabled()

    val spanKey = remember(repoSlug, span, targetLang) {
        "$repoSlug|${span.fromVersion}|${span.toVersion}|${span.releases.size}|${span.truncated}|$targetLang"
    }
    val validApkFile = retainedApkFile?.takeIf { it.name.endsWith(".apk", ignoreCase = true) }
    val apkKey = validApkFile?.absolutePath
    var loading by remember(spanKey) { mutableStateOf(false) }
    var crossCheckLoading by remember(spanKey) { mutableStateOf(false) }
    var expanded by remember(spanKey) { mutableStateOf(false) }
    var report by remember(spanKey) { mutableStateOf<ReleaseSummaryReport?>(null) }
    var errorCode by remember(spanKey) { mutableStateOf<String?>(null) }
    var crossCheckEnabled by remember(spanKey) { mutableStateOf(false) }
    var cachedApkDiff by remember(spanKey, apkKey) {
        mutableStateOf<PreInstallDiffReport?>(null)
    }

    // 待装 APK 变更或被删除时，清理旧的核对结论并复位开关，防止展示过期结果
    LaunchedEffect(spanKey, apkKey) {
        crossCheckEnabled = false
        crossCheckLoading = false
        report = report?.copy(apkCrossCheck = null)
    }

    suspend fun computeApkDiffIfNeeded(): PreInstallDiffReport? {
        val file = validApkFile ?: return null
        cachedApkDiff?.let { return it }
        val inspector = app.container.appInspector
        val candidate = inspector.inspectLocalApkFiles(listOf(file), includeDex = false) ?: return null
        val targetPkg = candidate.packageName.takeIf { it.isNotBlank() }
            ?: linkedPackage?.takeIf { it.isNotBlank() }
        val installed = targetPkg?.let { inspector.inspectInstalledApp(it) }
        val diff = if (installed != null) {
            PreInstallDiffEngine.compare(installed, candidate)
        } else {
            PreInstallDiffEngine.inspectFirstInstall(candidate)
        }
        cachedApkDiff = diff
        return diff
    }

    fun triggerSummarize(withCrossCheck: Boolean, forceRefresh: Boolean = false) {
        if (loading || crossCheckLoading) return
        if (!hasTranslationKey) {
            onOpenTranslationSettings()
            return
        }
        val isCrossCheckOnly = report != null && withCrossCheck && !forceRefresh
        if (isCrossCheckOnly) crossCheckLoading = true else loading = true
        errorCode = null
        scope.launch {
            val start = System.currentTimeMillis()
            try {
                val apkDiff = if (withCrossCheck) computeApkDiffIfNeeded() else null
                if (withCrossCheck && apkDiff == null) {
                    errorCode = "E-APK"
                    crossCheckEnabled = false
                    return@launch
                }
                val res = ReleaseSummaryEngine.summarize(
                    translator = app.container.translator,
                    repoSlug = repoSlug,
                    span = span,
                    targetLang = targetLang,
                    apkDiff = apkDiff,
                    forceRefresh = forceRefresh,
                )
                val elapsed = System.currentTimeMillis() - start
                if (res !is ReleaseSummaryResult.Success || !res.fromCache) {
                    if (motion && elapsed < MIN_SUMMARY_DWELL_MS) {
                        delay(MIN_SUMMARY_DWELL_MS - elapsed)
                    }
                }
                when (res) {
                    is ReleaseSummaryResult.Success -> {
                        report = res.report
                        expanded = true
                    }
                    is ReleaseSummaryResult.Failure -> {
                        errorCode = res.errorCode
                        if (isCrossCheckOnly) crossCheckEnabled = false
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                errorCode = "E-TR"
                if (isCrossCheckOnly) crossCheckEnabled = false
            } finally {
                loading = false
                crossCheckLoading = false
            }
        }
    }

    // 若本机磁盘缓存已有该版本跨度的速读，打开即静默恢复为可一键展开状态（零额外 Token 消耗）
    LaunchedEffect(spanKey, hasTranslationKey) {
        if (!hasTranslationKey || report != null) return@LaunchedEffect
        val key = ReleaseSummaryEngine.buildCacheKey(repoSlug, span, apkDiff = null)
        val cachedRaw = app.container.translator.getCachedByKey(key, targetLang)
        if (!cachedRaw.isNullOrBlank()) {
            val parsed = ReleaseSummaryEngine.parseResponse(cachedRaw, expectApkCheck = false)
            if (!parsed.isEmpty) {
                report = parsed
            }
        }
    }

    val actionPhase = when {
        loading -> "loading"
        report != null -> "loaded"
        else -> "idle"
    }

    CandyCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            // 顶部主行：标题与动作钮独立成行，动作槽锁定 34dp 高度防跳变
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 34.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.release_summary_title),
                    style = MiuixTheme.textStyles.headline2,
                    color = scheme.onSurfaceContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(8.dp))
                AnimatedContent(
                    targetState = actionPhase to expanded,
                    contentKey = { it.first to it.second },
                    transitionSpec = {
                        val spec = if (motion) {
                            fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) togetherWith
                                fadeOut(tween(Motion.PRESS))
                        } else {
                            EnterTransition.None togetherWith ExitTransition.None
                        }
                        spec.using(SizeTransform(clip = false) { _, _ -> snap() })
                    },
                    label = "releaseSummaryAction",
                ) { (phase, isExpanded) ->
                    when (phase) {
                        "loading" -> Row(
                            modifier = Modifier.height(34.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LoadingDots()
                            Text(
                                text = stringResource(R.string.release_summary_generating),
                                style = MiuixTheme.textStyles.footnote1,
                                color = scheme.onSurfaceContainerVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }

                        "loaded" -> Box(
                            modifier = Modifier
                                .offset(x = TextActionInset)
                                .heightIn(min = 34.dp)
                                .squircleClip(CandyRadius.Compact)
                                .clickable(role = Role.Button) { expanded = !expanded }
                                .padding(horizontal = TextActionInset, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(
                                    if (isExpanded) R.string.pre_install_diff_collapse_list
                                    else R.string.release_summary_expand,
                                ),
                                style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                                color = if (isExpanded) scheme.onBackgroundVariant else scheme.primaryVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }

                        else -> Box(
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .squircleSurface(
                                    color = if (hasTranslationKey) scheme.primary else scheme.primaryContainer,
                                    cornerRadius = CandyRadius.Pill,
                                )
                                .squircleClip(CandyRadius.Pill)
                                .clickable(role = Role.Button) {
                                    triggerSummarize(withCrossCheck = false)
                                }
                                .padding(horizontal = 13.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(
                                    if (hasTranslationKey) R.string.release_summary_action_generate
                                    else R.string.release_summary_action_configure,
                                ),
                                style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                                color = if (hasTranslationKey) scheme.onPrimary else scheme.onPrimaryContainer,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            // 独立版本跨度语义行：版本号与计数均为独立不可折断语义块，消灭孤字换行
            Spacer(Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = span.fromVersion,
                    style = MonoTokenStyle,
                    color = scheme.onSurfaceContainerVariant,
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
                    text = span.toVersion,
                    style = MonoTokenStyle,
                    color = scheme.onSurfaceContainerVariant,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    text = "·",
                    style = MiuixTheme.textStyles.footnote1,
                    color = scheme.onBackgroundVariant,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    text = if (span.truncated) {
                        pluralStringResource(
                            R.plurals.release_summary_version_count_truncated,
                            span.releases.size,
                            span.releases.size,
                        )
                    } else {
                        pluralStringResource(
                            R.plurals.release_summary_version_count,
                            span.releases.size,
                            span.releases.size,
                        )
                    },
                    style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onBackgroundVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            // 未展开时的简洁引导文案（平滑收展，缓存已就绪时提示可直接展开）
            CandyExpandableVisibility(
                visible = !expanded,
                motionEnabled = motion,
                label = "releaseSummaryIdleHint",
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = when {
                            report != null -> stringResource(R.string.release_summary_cached_ready_hint)
                            !hasTranslationKey -> stringResource(R.string.release_summary_need_config_hint)
                            span.isUpdateSpan -> stringResource(R.string.release_summary_idle_update_hint, span.fromVersion)
                            else -> stringResource(R.string.release_summary_idle_recent_hint, span.releases.size)
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onSurfaceContainerVariant,
                    )
                }
            }

            // 错误提示与恢复操作
            errorCode?.let { code ->
                Spacer(Modifier.height(8.dp))
                val isConfigErr = code in setOf("HTTP 401", "HTTP 403", "HTTP 404", "E-KEY", "E-URL", "E-NOKEY")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.release_summary_error, code),
                        style = MiuixTheme.textStyles.footnote1,
                        color = semantic.error,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .offset(x = TextActionInset)
                            .squircleClip(CandyRadius.Compact)
                            .clickable(role = Role.Button) {
                                if (isConfigErr) onOpenTranslationSettings()
                                else triggerSummarize(withCrossCheck = crossCheckEnabled)
                            }
                            .padding(horizontal = TextActionInset, vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(
                                if (isConfigErr) R.string.release_summary_action_configure
                                else R.string.retry,
                            ),
                            style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                            color = scheme.primaryVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            // 速读正文（平滑展开）
            val currentReport = report
            CandyExpandableVisibility(
                visible = expanded && currentReport != null,
                motionEnabled = motion,
                label = "releaseSummaryBody",
            ) {
                if (currentReport != null) {
                    val divider = sheetDividerColor()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        HorizontalDivider(thickness = CandyStroke.Hairline, color = divider)

                        if (currentReport.breaking.isNotEmpty()) {
                            SummarySectionBlock(
                                pillLabel = stringResource(R.string.release_summary_section_breaking),
                                pillBg = semantic.warningContainer,
                                pillFg = semantic.warning,
                                items = currentReport.breaking,
                                itemColor = scheme.onSurfaceContainer,
                            )
                        }
                        if (currentReport.features.isNotEmpty()) {
                            SummarySectionBlock(
                                pillLabel = stringResource(R.string.release_summary_section_features),
                                pillBg = scheme.primaryContainer,
                                pillFg = scheme.onPrimaryContainer,
                                items = currentReport.features,
                                itemColor = scheme.onSurfaceContainer,
                            )
                        }
                        if (currentReport.fixes.isNotEmpty()) {
                            SummarySectionBlock(
                                pillLabel = stringResource(R.string.release_summary_section_fixes),
                                pillBg = semantic.successContainer,
                                pillFg = semantic.success,
                                items = currentReport.fixes,
                                itemColor = scheme.onSurfaceContainerVariant,
                            )
                        }

                        // 1 + 3 联动模块：仅当本仓库已有落盘待装 .apk 时出现，L2 嵌套表面 + 细描边
                        if (validApkFile != null) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .squircleSurface(
                                        color = scheme.surfaceContainerHigh,
                                        cornerRadius = CandyRadius.Inner,
                                    )
                                    .squircleBorder(
                                        width = CandyStroke.Hairline,
                                        color = divider,
                                        cornerRadius = CandyRadius.Inner,
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .toggleable(
                                            value = crossCheckEnabled,
                                            enabled = !crossCheckLoading && !loading,
                                            role = Role.Switch,
                                            onValueChange = { checked ->
                                                crossCheckEnabled = checked
                                                if (checked && currentReport.apkCrossCheck == null) {
                                                    triggerSummarize(withCrossCheck = true)
                                                }
                                            },
                                        ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(R.string.release_summary_cross_check_title),
                                        style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                                        color = scheme.onSurfaceContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Switch(
                                        checked = crossCheckEnabled,
                                        onCheckedChange = null,
                                        enabled = !crossCheckLoading && !loading,
                                    )
                                }

                                CandyExpandableVisibility(
                                    visible = crossCheckEnabled,
                                    motionEnabled = motion,
                                    label = "releaseSummaryCrossCheck",
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp),
                                    ) {
                                        val checkResult = currentReport.apkCrossCheck
                                        if (crossCheckLoading) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                LoadingDots()
                                                Text(
                                                    text = stringResource(R.string.release_summary_cross_check_running),
                                                    style = MiuixTheme.textStyles.footnote1,
                                                    color = scheme.onSurfaceContainerVariant,
                                                )
                                            }
                                        } else if (checkResult != null) {
                                            val (statusLabel, statusColor) = when (checkResult.status) {
                                                ApkCrossCheckStatus.CONSISTENT ->
                                                    stringResource(R.string.release_summary_cross_check_consistent) to semantic.success
                                                ApkCrossCheckStatus.ATTENTION ->
                                                    stringResource(R.string.release_summary_cross_check_attention) to semantic.warning
                                                ApkCrossCheckStatus.UNVERIFIED ->
                                                    stringResource(R.string.release_summary_cross_check_unverified) to scheme.onSurfaceContainerVariant
                                            }
                                            Text(
                                                text = stringResource(
                                                    R.string.release_summary_cross_check_result,
                                                    statusLabel,
                                                    checkResult.detail,
                                                ),
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = if (checkResult.status == ApkCrossCheckStatus.ATTENTION) {
                                                    statusColor
                                                } else {
                                                    scheme.onSurfaceContainerVariant
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 底部单行边界说明
                        Text(
                            text = stringResource(R.string.release_summary_footnote),
                            style = MiuixTheme.textStyles.footnote2,
                            color = scheme.onBackgroundVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummarySectionBlock(
    pillLabel: String,
    pillBg: Color,
    pillFg: Color,
    items: List<String>,
    itemColor: Color,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .squircleSurface(color = pillBg, cornerRadius = CandyRadius.Pill)
                .squircleBorder(
                    width = CandyStroke.Hairline,
                    color = pillFg.copy(alpha = 0.24f),
                    cornerRadius = CandyRadius.Pill,
                )
                .padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text(
                text = pillLabel,
                style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
                color = pillFg,
                maxLines = 1,
                softWrap = false,
            )
        }
        val bodyStyle = MiuixTheme.textStyles.body2
        val bulletTopPad = with(LocalDensity.current) {
            ((bodyStyle.lineHeight.toDp() - 4.dp) / 2f).coerceAtLeast(4.dp)
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEach { bullet ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .width(12.dp)
                            .padding(top = bulletTopPad),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(4.dp)
                                .background(itemColor.copy(alpha = 0.55f), CircleShape),
                        )
                    }
                    Text(
                        text = bullet,
                        style = bodyStyle,
                        color = itemColor,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
