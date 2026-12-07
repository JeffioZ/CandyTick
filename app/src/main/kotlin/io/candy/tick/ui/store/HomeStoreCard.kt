package io.candy.tick.ui.store

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.data.model.StorePreferences
import io.candy.tick.data.model.StoreState
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.ui.common.LoadingDots
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PressableCard
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.rememberMinDwellBusy
import io.candy.tick.ui.common.statusTextTransition
import io.candy.tick.ui.theme.CandyRadius
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** A home entry whose title and position are stable while repositories and stores refresh independently. */
@Composable
internal fun HomeStoreCard(
    prefs: StorePreferences,
    storeState: StoreState,
    checking: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    alwaysShowWhenEnabled: Boolean = false,
    onVisibleChanged: ((Boolean) -> Unit)? = null,
) {
    val cache = (LocalContext.current.applicationContext as CandyTickApp).container.installedAppCache
    val scan by cache.scan.collectAsStateWithLifecycle()
    val byPackage = remember(scan) { scan?.apps.orEmpty().associateBy { it.packageName } }
    val scanComplete = scan?.complete
    val (count, pendingCount) = remember(prefs, storeState.updates, storeState.signatures, storeState.sourceChecks, byPackage, scanComplete) {
        var confirmed = 0
        var pending = 0
        for (entry in storeState.updates.values) {
            val local = byPackage[entry.packageName]
            if (local == null && scanComplete == true) continue
            if (StoreCatalog.confirmedCandidate(entry, prefs, storeState, local) != null) {
                confirmed++
            } else if (StoreCatalog.actionableCandidate(entry, prefs, storeState.signatures, local) != null) {
                pending++
            }
        }
        confirmed to pending
    }
    val incomplete = storeState.lastCheckComplete == false || scanComplete == false
    val failedCount = storeState.lastFailedStoreIds.count { it in prefs.enabledStores }
    val showWithResults = alwaysShowWhenEnabled || count > 0 || pendingCount > 0 || incomplete || !prefs.hideHomeCardWhenUpToDate
    // Scans and remote results publish separately. Do not insert or remove the home card mid-check.
    var showAtRest by remember { mutableStateOf(showWithResults) }
    val storesEnabled = prefs.isActive
    val showingCheck = rememberMinDwellBusy(storesEnabled && showAtRest && checking, minDwellMs = 900L)
    if (!checking && !showingCheck) SideEffect { showAtRest = showWithResults }
    // A quick up-to-date result may hide the card. Let its visible check finish first.
    val visible = storesEnabled && (showingCheck || if (checking) showAtRest else showWithResults)
    LaunchedEffect(visible) {
        onVisibleChanged?.invoke(visible)
    }

    val issue = when {
        pendingCount > 0 -> pluralStringResource(R.plurals.store_pending_candidate_count, pendingCount, pendingCount)
        failedCount > 0 -> stringResource(R.string.store_incomplete_source_count, failedCount)
        incomplete -> stringResource(R.string.store_check_incomplete)
        else -> null
    }
    val status = when {
        showingCheck -> stringResource(R.string.store_checking_empty_title)
        count > 0 -> {
            val updates = pluralStringResource(R.plurals.store_home_updatable, count, count)
            if (issue == null) updates else stringResource(R.string.store_home_combined_status, updates, issue)
        }
        issue != null -> issue
        storeState.lastCheckComplete == null -> stringResource(R.string.store_not_checked_yet)
        else -> stringResource(R.string.store_empty_updatable_title)
    }
    val emphasize = !showingCheck && count > 0
    // Preserve the last visible content for the short exit transition.
    val content = Triple(status, emphasize, showingCheck)
    var lastContent by remember { mutableStateOf(content) }
    if (visible) SideEffect { lastContent = content }
    val (shownStatus, shownEmphasis, shownCheck) = if (visible) content else lastContent
    val motionEnabled = rememberMotionEnabled()

    AnimatedVisibility(
        visible = visible,
        enter = if (motionEnabled) {
            expandVertically(
                animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
                expandFrom = Alignment.Top,
            ) + fadeIn(tween(Motion.PHASE))
        } else EnterTransition.None,
        exit = if (motionEnabled) {
            shrinkVertically(
                animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
                shrinkTowards = Alignment.Top,
            ) + fadeOut(tween(Motion.MICRO))
        } else ExitTransition.None,
        label = "homeStoreCard",
    ) {
        val scheme = MiuixTheme.colorScheme
        PressableCard(onClick = onClick, modifier = modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(scheme.primaryContainer, RoundedCornerShape(CandyRadius.Inner)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_package),
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.store_updates_title),
                        style = MiuixTheme.textStyles.title4,
                        color = scheme.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    AnimatedContent(
                        targetState = Triple(shownCheck, shownStatus, shownEmphasis),
                        contentKey = { (isChecking, text, _) -> isChecking to text },
                        transitionSpec = { statusTextTransition(motionEnabled) },
                        modifier = Modifier.fillMaxWidth(),
                        label = "homeStoreCardStatus",
                    ) { (isChecking, text, isEmphasized) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (isChecking) LoadingDots(contentDescription = null)
                            Text(
                                text = text,
                                style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                                color = if (isEmphasized) scheme.primaryVariant else scheme.onSurfaceContainerVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                val showCountBadge = !shownCheck && count > 0
                var lastCount by remember { mutableIntStateOf(count.coerceAtLeast(1)) }
                SideEffect { if (count > 0) lastCount = count }
                val displayCount = if (count > 0) count else lastCount
                AnimatedVisibility(
                    visible = showCountBadge,
                    enter = if (motionEnabled) {
                        expandHorizontally(tween(Motion.PRESS), expandFrom = Alignment.End, clip = false) +
                            fadeIn(tween(Motion.MICRO, delayMillis = Motion.PRESS, easing = Motion.Decelerate))
                    } else EnterTransition.None,
                    exit = if (motionEnabled) {
                        fadeOut(tween(Motion.PRESS)) +
                            shrinkHorizontally(tween(Motion.PRESS, delayMillis = Motion.PRESS), shrinkTowards = Alignment.End, clip = false)
                    } else ExitTransition.None,
                    label = "homeStoreCountBadge",
                ) {
                    Box(
                        modifier = Modifier
                            .background(scheme.primaryContainer, CircleShape)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = displayCount.toString(),
                            style = MiuixTheme.textStyles.footnote2.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = scheme.onPrimaryContainer,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = scheme.onSurfaceContainerVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
