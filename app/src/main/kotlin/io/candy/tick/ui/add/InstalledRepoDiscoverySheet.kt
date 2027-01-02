package io.candy.tick.ui.add

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.InstalledRepoCandidate
import io.candy.tick.data.InstalledRepoDiscovery
import io.candy.tick.data.RepoInfoResult
import io.candy.tick.data.RepoRepository
import io.candy.tick.ui.common.AppIconSlot
import io.candy.tick.ui.common.AppIconSpec
import io.candy.tick.ui.common.CandyDialog
import io.candy.tick.ui.common.LoadingDots
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.SecondaryButton
import io.candy.tick.ui.common.SheetCard
import io.candy.tick.ui.common.TextActionInset
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.MonoTokenStyle
import io.candy.tick.ui.theme.SectionLabelStyle
import io.candy.tick.util.RepoHintSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val MIN_SCAN_DWELL_MS = 380L

@Composable
internal fun InstalledRepoDiscoverySheet(
    show: Boolean,
    repository: RepoRepository,
    baselineScope: CoroutineScope,
    subscribedKeys: Set<String>,
    subscribedPackages: Map<String, String>,
    onDismiss: () -> Unit,
    onCompleted: (String) -> Unit,
) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val scope = rememberCoroutineScope()
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()

    var scanNonce by remember { mutableIntStateOf(0) }
    var hasScannedOnce by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(true) }
    var candidates by remember { mutableStateOf<List<InstalledRepoCandidate>>(emptyList()) }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var importing by remember { mutableStateOf(false) }
    var pendingCompletionMsg by remember { mutableStateOf<String?>(null) }
    // 退场动画期间冻结订阅快照，避免导入完成后收起瞬间列表重排、按钮闪烁跳变
    var frozenSubscribedKeys by remember { mutableStateOf(subscribedKeys) }
    var frozenSubscribedPackages by remember { mutableStateOf(subscribedPackages) }
    SideEffect {
        if (show && !importing) {
            frozenSubscribedKeys = subscribedKeys
            frozenSubscribedPackages = subscribedPackages
        }
    }

    fun isAlreadySubscribed(item: InstalledRepoCandidate): Boolean =
        item.normalizedKey in frozenSubscribedKeys || item.packageName in frozenSubscribedPackages

    LaunchedEffect(show, scanNonce) {
        if (!show) return@LaunchedEffect
        val showInitialSpinner = !hasScannedOnce || candidates.isEmpty()
        if (showInitialSpinner) scanning = true
        val start = System.currentTimeMillis()
        val found = InstalledRepoDiscovery.scanInstalled(context)
        val elapsed = System.currentTimeMillis() - start
        if (showInitialSpinner && motion && elapsed < MIN_SCAN_DWELL_MS) {
            delay(MIN_SCAN_DWELL_MS - elapsed)
        }
        val prevKeys = candidates.mapTo(HashSet()) { it.normalizedKey }
        candidates = found
        hasScannedOnce = true
        if (showInitialSpinner) {
            // 首次扫描默认勾选尚未订阅且来自 Manifest 明确声明的仓库（包名线索由用户自行确认或一键全选）
            selectedKeys = found
                .filter { !isAlreadySubscribed(it) && it.source == RepoHintSource.MANIFEST }
                .mapTo(LinkedHashSet()) { it.normalizedKey }
                .ifEmpty {
                    found.filter { !isAlreadySubscribed(it) }
                        .mapTo(LinkedHashSet()) { it.normalizedKey }
                }
        } else {
            // 后台静默重扫：保留用户已勾选状态，仅清理已失效条目并自动补选新发现的 Manifest 候选
            val foundEligible = found.filter { !isAlreadySubscribed(it) }
            val eligibleSet = foundEligible.mapTo(HashSet()) { it.normalizedKey }
            val newlyAddedManifest = foundEligible
                .filter { it.normalizedKey !in prevKeys && it.source == RepoHintSource.MANIFEST }
                .map { it.normalizedKey }
            selectedKeys = selectedKeys.intersect(eligibleSet) + newlyAddedManifest
        }
        scanning = false
    }

    val orderedCandidates = remember(candidates, frozenSubscribedKeys, frozenSubscribedPackages) {
        candidates.sortedBy { if (isAlreadySubscribed(it)) 1 else 0 }
    }
    val eligibleKeys = remember(candidates, frozenSubscribedKeys, frozenSubscribedPackages) {
        candidates.filter { !isAlreadySubscribed(it) }.map { it.normalizedKey }.toSet()
    }
    val activeSelection = remember(selectedKeys, eligibleKeys) {
        selectedKeys.intersect(eligibleKeys)
    }
    val allSelected = eligibleKeys.isNotEmpty() && activeSelection.size == eligibleKeys.size

    // show 直通（勿用 if 包裹）：保证退场动画完整播放，onDismissFinished 仅复位导入态并弹提示
    CandyDialog(
        show = show,
        onDismissRequest = if (importing) null else onDismiss,
        onDismissFinished = {
            if (!show) {
                val doneMsg = pendingCompletionMsg
                pendingCompletionMsg = null
                importing = false
                if (doneMsg != null) onCompleted(doneMsg)
            }
        },
        title = stringResource(R.string.add_discover_local_title),
        summary = stringResource(R.string.add_discover_local_privacy),
    ) {
        val phase = when {
            scanning -> "loading"
            candidates.isEmpty() -> "empty"
            else -> "list"
        }

        AnimatedContent(
            targetState = phase,
            modifier = Modifier.fillMaxWidth(),
            transitionSpec = {
                val spec = if (motion) {
                    fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate)) togetherWith
                        fadeOut(tween(Motion.PRESS))
                } else {
                    EnterTransition.None togetherWith ExitTransition.None
                }
                spec.using(
                    SizeTransform(clip = false) { _, _ ->
                        if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else androidx.compose.animation.core.snap()
                    },
                )
            },
            label = "installedDiscoveryPhase",
        ) { curPhase ->
            when (curPhase) {
                "loading" -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(216.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LoadingDots()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.add_discover_local_scanning),
                            style = MiuixTheme.textStyles.body2,
                            color = scheme.onSurfaceContainerVariant,
                        )
                    }
                }

                "empty" -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(216.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(R.string.add_discover_local_empty),
                        style = MiuixTheme.textStyles.body2,
                        color = scheme.onSurfaceContainerVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    SecondaryButton(
                        text = stringResource(R.string.add_discover_local_rescan),
                        onClick = { scanNonce++ },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                else -> Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 28.dp)
                            .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.add_discover_local_count, candidates.size),
                            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onBackgroundVariant,
                        )
                        if (eligibleKeys.isNotEmpty() && !importing) {
                            Box(
                                modifier = Modifier
                                    .offset(x = TextActionInset)
                                    .squircleClip(CandyRadius.Compact)
                                    .clickable(role = Role.Button) {
                                        selectedKeys = if (allSelected) emptySet() else eligibleKeys
                                    }
                                    .padding(horizontal = TextActionInset, vertical = 4.dp),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                Text(
                                    text = stringResource(
                                        if (allSelected) R.string.add_discover_local_unselect_all
                                        else R.string.add_discover_local_select_all,
                                    ),
                                    style = SectionLabelStyle,
                                    color = scheme.primaryVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }

                    val listScrollState = rememberScrollState()
                    SheetCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(
                                    state = listScrollState,
                                    enabled = listScrollState.maxValue > 0,
                                ),
                        ) {
                            val dividerColor = sheetDividerColor()
                            orderedCandidates.forEachIndexed { index, item ->
                                val linkedRepoName = frozenSubscribedPackages[item.packageName]
                                val alreadySubscribed = item.normalizedKey in frozenSubscribedKeys || linkedRepoName != null
                                val checked = !alreadySubscribed && item.normalizedKey in activeSelection
                                CandidateRow(
                                    item = item,
                                    displayRepoName = linkedRepoName ?: item.fullName,
                                    alreadySubscribed = alreadySubscribed,
                                    checked = checked,
                                    enabled = !importing && !alreadySubscribed,
                                    onToggle = {
                                        selectedKeys = if (checked) {
                                            selectedKeys - item.normalizedKey
                                        } else {
                                            selectedKeys + item.normalizedKey
                                        }
                                    },
                                )
                                if (index < orderedCandidates.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        thickness = CandyStroke.Hairline,
                                        color = dividerColor,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(
                        text = if (eligibleKeys.isEmpty()) {
                            stringResource(R.string.add_discover_local_all_subscribed)
                        } else {
                            stringResource(R.string.add_discover_local_subscribe_selected, activeSelection.size)
                        },
                        busyText = if (importing) stringResource(R.string.add_discover_local_subscribing) else null,
                        enabled = activeSelection.isNotEmpty() && !importing,
                        onClick = {
                            val chosen = candidates.filter { it.normalizedKey in activeSelection }
                            if (chosen.isEmpty() || importing) return@PrimaryButton
                            importing = true
                            scope.launch {
                                var addedCount = 0
                                var missedCount = 0
                                try {
                                    for (cand in chosen) {
                                        val fetched = try {
                                            repository.addPreview(cand.owner, cand.repo) as? RepoInfoResult.Fetched
                                        } catch (ce: kotlinx.coroutines.CancellationException) {
                                            throw ce
                                        } catch (_: Exception) {
                                            null
                                        }
                                        if (fetched != null) {
                                            val addRes = repository.addRepo(
                                                info = fetched.info,
                                                linkedPackage = cand.packageName,
                                                linkedLabel = cand.appLabel,
                                            )
                                            if (addRes is RepoRepository.AddResult.Added) {
                                                addedCount++
                                                baselineScope.launch { repository.syncInitialBaseline(addRes.repo.id) }
                                            }
                                        } else {
                                            missedCount++
                                        }
                                    }
                                } catch (ce: kotlinx.coroutines.CancellationException) {
                                    importing = false
                                    throw ce
                                }
                                val msg = when {
                                    addedCount == 0 -> resources.getString(R.string.add_local_import_none_found)
                                    missedCount == 0 -> resources.getString(R.string.add_local_import_done, addedCount)
                                    else -> resources.getString(R.string.add_local_import_partial, addedCount, missedCount)
                                }
                                // 保持导入态直至浮层退场动画结束，由 onDismissFinished 统一复位并弹出提示，避免收起瞬间跳变
                                pendingCompletionMsg = msg
                                onDismiss()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun CandidateRow(
    item: InstalledRepoCandidate,
    displayRepoName: String,
    alreadySubscribed: Boolean,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (enabled) {
                    Modifier.toggleable(
                        value = checked,
                        enabled = enabled,
                        role = Role.Checkbox,
                        onValueChange = { onToggle() },
                    )
                } else Modifier,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(22.dp),
            contentAlignment = Alignment.Center,
        ) {
            when {
                alreadySubscribed -> Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_check_circle),
                    contentDescription = null,
                    tint = scheme.onSurfaceContainerVariant.copy(alpha = 0.45f),
                    modifier = Modifier.size(20.dp),
                )
                checked -> Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_check_circle),
                    contentDescription = null,
                    tint = scheme.primaryVariant,
                    modifier = Modifier.size(20.dp),
                )
                else -> Box(
                    modifier = Modifier
                        .size(18.dp)
                        .border(1.5.dp, scheme.outline, CircleShape),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        AppIconSlot(
            packageName = item.packageName,
            size = AppIconSpec.CompactSize,
            corner = AppIconSpec.CompactCorner,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.appLabel,
                    style = MiuixTheme.textStyles.headline2,
                    color = if (alreadySubscribed) scheme.onSurfaceContainerVariant else scheme.onSurfaceContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                val badgeText = when {
                    alreadySubscribed -> stringResource(R.string.add_discover_subscribed)
                    item.source == RepoHintSource.MANIFEST -> stringResource(R.string.add_discover_local_src_manifest)
                    else -> stringResource(R.string.add_discover_local_src_package)
                }
                val dark = LocalDarkTheme.current
                val badgeBg = if (alreadySubscribed) {
                    scheme.primaryContainer
                } else {
                    scheme.onSurface.copy(alpha = if (dark) 0.08f else 0.06f)
                }
                val badgeFg = if (alreadySubscribed) scheme.onPrimaryContainer else scheme.onSurfaceContainer
                val badgeBorder = if (alreadySubscribed) {
                    scheme.primaryVariant.copy(alpha = 0.24f)
                } else {
                    scheme.onSurface.copy(alpha = if (dark) 0.16f else 0.12f)
                }
                Box(
                    modifier = Modifier
                        .squircleSurface(color = badgeBg, cornerRadius = CandyRadius.Pill)
                        .squircleBorder(width = CandyStroke.Hairline, color = badgeBorder, cornerRadius = CandyRadius.Pill)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = badgeText,
                        style = MiuixTheme.textStyles.footnote2,
                        color = badgeFg,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = displayRepoName,
                style = MonoTokenStyle,
                color = if (alreadySubscribed) scheme.onBackgroundVariant else scheme.primaryVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
