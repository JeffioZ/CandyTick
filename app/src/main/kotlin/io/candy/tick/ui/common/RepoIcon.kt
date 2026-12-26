package io.candy.tick.ui.common

import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.graphics.createBitmap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.candy.tick.R
import io.candy.tick.data.model.TrackedRepo
import io.candy.tick.ui.theme.AvatarPalette
import io.candy.tick.ui.theme.MonoTokenStyle
import io.candy.tick.util.CountFormat
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 仓库头像唯一来源（首页卡/搜索卡/预览卡/详情头卡共用）：
 * 已关联本机应用 → 真 APP 图标；未关联 → 智能双字母块（owner/repo 哈希 8 色环，135° 清新渐变）。
 */

/** 图标解码上限 = 全应用最大展示槽（48dp，首页与详情页统一）：所有槽共用一份缓存，
 *  解码不随槽位分裂（同应用出现两处只存一份位图）；新增更大槽位须同步改这里，
 *  否则位图被拉伸发虚 */
private val IconDecodeCeiling = 48.dp

@Composable
fun RepoIconBlock(repo: TrackedRepo, installedVersion: String?) {
    val pkg = repo.linkedPackage
    RepoAvatar(
        owner = repo.owner,
        repo = repo.repo,
        label = repo.noteName?.takeIf { it.isNotBlank() } ?: repo.repo,
        icon = repoAvatarIcon(pkg, rememberAppIconResult(pkg, refreshKey = installedVersion)),
        size = 48.dp,
        corner = 12.dp,
    )
}

@Composable
internal fun RepoAvatar(
    owner: String,
    repo: String,
    icon: AppIconResult?,
    size: Dp,
    corner: Dp,
    label: String = repo,
) {
    when {
        icon == null -> Box(
            Modifier.size(size).squircleBackground(color = MiuixTheme.colorScheme.secondaryVariant, cornerRadius = corner),
        )
        icon.bitmap != null -> AppIconImage(bitmap = icon.bitmap, size = size, corner = corner)
        else -> AvatarBlock(colorSeed = "$owner/$repo", label = label, size = size, corner = corner)
    }
}

@Composable
internal fun LinkedRepoAvatar(
    owner: String,
    repo: String,
    icon: AppIconResult?,
    label: String = repo,
) {
    if (rememberMotionEnabled()) {
        Crossfade(targetState = icon, animationSpec = tween(Motion.PHASE), label = "linkedAvatar") {
            RepoAvatar(owner = owner, repo = repo, icon = it, size = IconDecodeCeiling, corner = 12.dp, label = label)
        }
    } else {
        RepoAvatar(owner = owner, repo = repo, icon = icon, size = IconDecodeCeiling, corner = 12.dp, label = label)
    }
}

/** A completed lookup may have no icon if the app has been uninstalled. */
internal data class AppIconResult(val bitmap: ImageBitmap?, val lastUpdateTime: Long? = null)

private val ownerAvatar = AppIconResult(null)

/**
 * 进程级图标缓存：可见行随滚动反复进出组合，PM 解码不能每次重来。
 * key 含 lastUpdateTime——应用更新/重装后自动失效；8MB 字节限额（56dp×3x ARGB ≈ 113KB/枚）。
 * 另维护包级热键索引（latestKeyByPackage，仅存 cacheKey 字符串，不持 Bitmap 强引用，不架空 8MB LRU 上限），
 * 列表滚动复用时同步回查 iconCache，省去每次滑入视口的 PM Binder IPC；
 * 应用安装/卸载时由 CandyTickApp 主动失效，内存紧张时由 onTrimMemory 统一回收。
 */
private val latestKeyByPackage = java.util.concurrent.ConcurrentHashMap<String, String>()
private val iconCache = object : android.util.LruCache<String, AppIconResult>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: AppIconResult): Int =
        value.bitmap?.let { it.width * it.height * 4 } ?: 0

    override fun entryRemoved(evicted: Boolean, key: String, oldValue: AppIconResult, newValue: AppIconResult?) {
        if (evicted && newValue == null) {
            val firstAt = key.indexOf('@')
            val lastAt = key.lastIndexOf('@')
            if (firstAt > 0 && lastAt > firstAt) {
                val hotKey = "${key.substring(0, firstAt)}@${key.substring(lastAt + 1)}"
                latestKeyByPackage.remove(hotKey, key)
            }
        }
    }
}

internal fun invalidateAppIconCache(packageName: String) {
    val prefix = "$packageName@"
    latestKeyByPackage.keys.removeIf { it.startsWith(prefix) }
}

internal fun trimAppIconCache(level: Int) {
    if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
        iconCache.evictAll()
        latestKeyByPackage.clear()
    } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
        iconCache.trimToSize(iconCache.maxSize() / 2)
    }
}

/** Null reserves the avatar slot while its identity or bitmap is still being resolved. */
internal fun repoAvatarIcon(packageName: String?, result: AppIconResult?, matching: Boolean = false): AppIconResult? =
    if (packageName == null && !matching) ownerAvatar else result

/** 可见行才查询图标；包切换时先清空上一应用的位图。 */
@Composable
fun rememberAppIcon(packageName: String?): ImageBitmap? = rememberAppIconResult(packageName)?.bitmap

@Composable
internal fun rememberAppIconResult(
    packageName: String?,
    initial: AppIconResult? = null,
    refreshKey: Any? = null,
): AppIconResult? {
    if (packageName == null) return null
    val context = LocalContext.current
    val iconSizePx = with(LocalDensity.current) { IconDecodeCeiling.roundToPx().coerceAtLeast(1) }
    val hotKey = "$packageName@$iconSizePx"
    val hotCached = latestKeyByPackage[hotKey]?.let { iconCache.get(it) }
    if (hotCached != null && refreshKey == null) return hotCached
    return key(context, packageName, iconSizePx) {
        produceState(hotCached ?: initial, refreshKey) {
            val previous = value
            value = withContext(Dispatchers.IO) {
                try {
                    val pm = context.packageManager
                    val info = pm.getPackageInfo(packageName, 0)
                    val cacheKey = "$packageName@${info.lastUpdateTime}@$iconSizePx"
                    if (previous?.bitmap != null && previous.lastUpdateTime == info.lastUpdateTime) {
                        if (iconCache.get(cacheKey) == null) iconCache.put(cacheKey, previous)
                        latestKeyByPackage[hotKey] = cacheKey
                        previous
                    } else {
                        val resolved = iconCache.get(cacheKey) ?: AppIconResult(
                            info.applicationInfo?.loadIcon(pm)?.toImageBitmap(iconSizePx),
                            info.lastUpdateTime,
                        ).also { if (it.bitmap != null) iconCache.put(cacheKey, it) } // 空位图不入缓存：sizeOf=0 的条目永不被淘汰
                        if (resolved.bitmap != null) latestKeyByPackage[hotKey] = cacheKey
                        resolved
                    }
                } catch (_: Exception) {
                    latestKeyByPackage.remove(hotKey)
                    ownerAvatar
                }
            }
        }.value
    }
}

/**
 * star + 计数（详情头卡/搜索卡/预览卡名称行尾共用）：12dp 星标 + 3dp + footnote1 数字。
 * 整组光学下移 [STAR_OPTICAL_NUDGE]：CenterVertically 对的是标题行盒的几何中心，
 * 行盒含上下留白而字形墨迹中心略低——纯几何居中会让整组（星+数字）看起来偏高
 * （Icon Alignment 反模式：几何居中 ≠ 视觉居中）。实机仍觉偏高就调到 1.dp，单点参数。
 */
private val STAR_OPTICAL_NUDGE = 0.5.dp

@Composable
private fun StarCount(count: String, modifier: Modifier = Modifier) {
    val tint = MiuixTheme.colorScheme.onBackgroundVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.offset(y = STAR_OPTICAL_NUDGE),
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_star),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(12.dp),
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = count,
            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
            color = tint,
        )
    }
}

/** 计算单行「作者名 + 分支胶囊」弹性宽度配额：总宽够时不限制；单侧超长时短侧完整显示、长侧吃满剩余后省略；两侧超长按 52%/48% 保底分配。 */
internal fun computeElasticRowWidths(
    totalWidth: Int,
    gap: Int,
    leftNatural: Int,
    rightNatural: Int,
): Pair<Int?, Int?> {
    if (totalWidth <= 0 || leftNatural + gap + rightNatural <= totalWidth) return null to null
    val available = (totalWidth - gap).coerceAtLeast(0)
    val halfLeft = (available * 0.52f).roundToInt()
    val halfRight = (available - halfLeft).coerceAtLeast(0)
    return when {
        rightNatural <= halfRight -> (available - rightNatural).coerceAtLeast(0) to rightNatural
        leftNatural <= halfLeft -> leftNatural to (available - leftNatural).coerceAtLeast(0)
        else -> halfLeft to halfRight
    }
}

/** The badge shares the title line. The author subtitle can use all the space beside the avatar. */
@Composable
internal fun RepoIdentityHeader(
    owner: String,
    repo: String,
    title: String = repo,
    stars: Int? = null,
    titleMaxLines: Int = 1,
    authorMaxLines: Int = Int.MAX_VALUE,
    pinned: Boolean = false,
    branch: String? = null,
    isNonDefaultBranch: Boolean = false,
    onBranchClick: (() -> Unit)? = null,
    badge: (@Composable () -> Unit)? = null,
    animateTitle: Boolean = false,
    copyableTitle: Boolean = false,
    avatar: @Composable () -> Unit,
) {
    val motionEnabled = rememberMotionEnabled()
    val pinProgress = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pinned) 1f else 0f,
        animationSpec = if (motionEnabled) tween(Motion.MICRO, easing = Motion.Decelerate) else snap(),
        label = "repoPinIcon",
    )
    val showPin by remember(pinned) {
        androidx.compose.runtime.derivedStateOf { pinned || pinProgress.value > 0.01f }
    }
    val density = LocalDensity.current
    val pinTint = MiuixTheme.colorScheme.onSurfaceContainerVariant
    val pinInlineContent = remember(pinTint, density) {
        mapOf(
            "pin" to InlineTextContent(
                placeholder = Placeholder(
                    width = with(density) { 17.dp.toSp() },
                    height = with(density) { 13.dp.toSp() },
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 4.dp)
                        .graphicsLayer {
                            val p = pinProgress.value
                            alpha = p
                            val s = 0.75f + 0.25f * p
                            scaleX = s
                            scaleY = s
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_pin_fill),
                        contentDescription = null,
                        tint = pinTint,
                        modifier = Modifier.size(13.dp),
                    )
                }
            },
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        avatar()
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    @Composable
                    fun headerTitle(value: String, titleModifier: Modifier = Modifier) {
                        val copyMod = titleModifier.longPressCopy(
                            label = stringResource(R.string.copy_label_repo_name),
                            value = "$owner/$repo",
                            enabled = copyableTitle,
                        )
                        if (showPin) {
                            val pinnedText = remember(value) {
                                buildAnnotatedString {
                                    append(value)
                                    // \u2060 (WORD JOINER) keeps the trailing pin attached to the last character on wrap.
                                    // alternateText must be non-empty for Compose's appendInlineContent require check;
                                    // \u200B stays silent in TalkBack while the card's stateDescription announces pinned.
                                    append('\u2060')
                                    appendInlineContent("pin", "\u200B")
                                }
                            }
                            Text(
                                text = pinnedText,
                                inlineContent = pinInlineContent,
                                style = MiuixTheme.textStyles.title4,
                                color = MiuixTheme.colorScheme.onBackground,
                                maxLines = titleMaxLines,
                                overflow = TextOverflow.Ellipsis,
                                modifier = copyMod,
                            )
                        } else {
                            Text(
                                text = value,
                                style = MiuixTheme.textStyles.title4,
                                color = MiuixTheme.colorScheme.onBackground,
                                maxLines = titleMaxLines,
                                overflow = TextOverflow.Ellipsis,
                                modifier = copyMod,
                            )
                        }
                    }
                    if (animateTitle) {
                        AnimatedContent(
                            targetState = title,
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier.weight(1f, fill = false),
                            transitionSpec = {
                                statusTextTransition(
                                    motion = motionEnabled,
                                    sizeTransform = SizeTransform(clip = false) { _, _ ->
                                        if (motionEnabled) tween(Motion.PHASE, easing = Motion.Decelerate) else snap()
                                    },
                                )
                            },
                            label = "repoHeaderTitle",
                        ) { headerTitle(it) }
                    } else {
                        headerTitle(title, Modifier.weight(1f, fill = false))
                    }
                    if (stars != null) {
                        Spacer(Modifier.width(8.dp))
                        StarCount(CountFormat.format(stars))
                    }
                }
                badge?.invoke()
            }
            val author = remember(owner) { AnnotatedString(owner) }
            if (branch != null) {
                AuthorWithBranchRow(
                    author = author,
                    branch = branch,
                    isNonDefault = isNonDefaultBranch,
                    onBranchClick = onBranchClick,
                )
            } else {
                val displayAuthor = remember(author, authorMaxLines) {
                    if (authorMaxLines == 1) {
                        author.text
                    } else {
                        // Android may move a whole slug past punctuation. Offer breaks between its parts.
                        buildString {
                            for (ch in author.text) {
                                append(ch)
                                if (ch == '-' || ch == '_' || ch == '.') append('\u200B')
                            }
                        }
                    }
                }
                Text(
                    text = displayAuthor,
                    style = MonoTokenStyle.copy(lineBreak = LineBreak.Simple),
                    color = MiuixTheme.colorScheme.onBackgroundVariant,
                    maxLines = authorMaxLines,
                    softWrap = authorMaxLines != 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clearAndSetSemantics { text = author },
                )
            }
        }
    }
}

@Composable
private fun AuthorWithBranchRow(
    author: AnnotatedString,
    branch: String,
    isNonDefault: Boolean,
    onBranchClick: (() -> Unit)?,
) {
    val scheme = MiuixTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val authorStyle = MonoTokenStyle
    val branchTextStyle = MiuixTheme.textStyles.footnote2
    val branchStyle = remember(branchTextStyle) {
        MonoTokenStyle.copy(
            fontSize = branchTextStyle.fontSize,
            lineHeight = branchTextStyle.lineHeight,
        )
    }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val gapPx = with(density) { 8.dp.roundToPx() }
        val branchChromePx = with(density) {
            val base = if (onBranchClick != null) {
                8.dp + 12.dp + 4.dp + 2.dp + 11.dp + 6.dp
            } else {
                8.dp + 12.dp + 4.dp + 8.dp
            }
            base.roundToPx() + 4
        }
        val authorMeasured = remember(measurer, author.text, authorStyle) {
            measurer.measure(author.text, authorStyle, maxLines = 1, softWrap = false).size
        }
        val authorNaturalPx = authorMeasured.width
        val authorHeightPx = authorMeasured.height
        val branchTextPx = remember(measurer, branch, branchStyle) {
            measurer.measure(branch, branchStyle, maxLines = 1, softWrap = false).size.width
        }
        val (authorMaxPx, branchMaxPx) = computeElasticRowWidths(
            totalWidth = constraints.maxWidth,
            gap = gapPx,
            leftNatural = authorNaturalPx,
            rightNatural = branchTextPx + branchChromePx,
        )
        val authorMaxDp = authorMaxPx?.let { with(density) { it.toDp() } }
        val branchMaxDp = branchMaxPx?.let { with(density) { it.toDp() } }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = author.text,
                style = authorStyle,
                color = scheme.onBackgroundVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = (authorMaxDp?.let { Modifier.widthIn(max = it) } ?: Modifier)
                    .clearAndSetSemantics { text = author },
            )
            // 保持与首页无分支行完全一致的行高，分支胶囊及触控热区围绕作者行中线上下外延居中，
            // 避免详情页主副标题相对 48dp 头像发生上下错位。
            BranchChip(
                branch = branch,
                isNonDefault = isNonDefault,
                textStyle = branchStyle,
                onClick = onBranchClick,
                modifier = (branchMaxDp?.let { Modifier.widthIn(max = it) } ?: Modifier)
                    .layout { measurable, childConstraints ->
                        val placeable = measurable.measure(childConstraints)
                        val rowHeight = authorHeightPx.coerceAtLeast(1)
                        layout(placeable.width, rowHeight) {
                            placeable.placeRelative(0, (rowHeight - placeable.height) / 2)
                        }
                    },
            )
        }
    }
}

@Composable
private fun BranchChip(
    branch: String,
    isNonDefault: Boolean,
    textStyle: TextStyle,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val duration = if (motion) Motion.PHASE else 0
    val bg by animateColorAsState(
        targetValue = if (isNonDefault) scheme.primaryContainer else scheme.surfaceContainerHigh,
        animationSpec = tween(duration),
        label = "branchChipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (isNonDefault) scheme.onPrimaryContainer else scheme.onBackgroundVariant,
        animationSpec = tween(duration),
        label = "branchChipFg",
    )
    val a11y = stringResource(
        if (onClick != null) R.string.branch_switch_a11y else R.string.branch_current_a11y,
        branch,
    )
    val chipModifier = if (onClick != null) {
        val pressSrc = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val indication = androidx.compose.foundation.LocalIndication.current
        modifier
            .clickable(interactionSource = pressSrc, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = a11y }
            .padding(vertical = 4.dp)
            .clip(CircleShape)
            .background(bg, CircleShape)
            .indication(pressSrc, indication)
            .padding(start = 8.dp, top = 2.dp, end = 6.dp, bottom = 2.dp)
    } else {
        modifier
            .semantics(mergeDescendants = true) { contentDescription = a11y }
            .clip(CircleShape)
            .background(bg, CircleShape)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    }
    Box(modifier = chipModifier, contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_git_branch),
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(12.dp),
            )
            Spacer(Modifier.width(4.dp))
            AnimatedContent(
                targetState = branch,
                modifier = Modifier.weight(1f, fill = false),
                transitionSpec = {
                    statusTextTransition(
                        motion = motion,
                        sizeTransform = SizeTransform(clip = false) { _, _ ->
                            if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap()
                        },
                    )
                },
                label = "branchChipText",
            ) { name ->
                Text(
                    text = name,
                    style = textStyle,
                    color = fg,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onClick != null) {
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_down),
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
    }
}

@Composable
private fun AvatarBlock(colorSeed: String, label: String, size: Dp, corner: Dp) {
    val (start, end) = remember(colorSeed) { avatarGradient(colorSeed) }
    val monogram = remember(label) { smartRepoMonogram(label) }
    val baseDensity = LocalDensity.current
    val fontSize = if (monogram.length > 1) (size.value * 0.34f).sp else (size.value * 0.40f).sp
    // 头像内字母属图形徽章（右侧已有随系统缩放的完整标题），锁定 fontScale=1f 防大字号挤爆并净化读屏
    CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1f)) {
        Box(
            modifier = Modifier
                .size(size)
                .squircleClip(corner)
                .background(
                    Brush.linearGradient(
                        listOf(start, end),
                        start = androidx.compose.ui.geometry.Offset(0f, 0f),
                        end = androidx.compose.ui.geometry.Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
                    ),
                )
                .squircleBorder(width = io.candy.tick.ui.theme.CandyStroke.Hairline, color = Color.White.copy(alpha = 0.16f), cornerRadius = corner)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = monogram,
                fontSize = fontSize,
                lineHeight = fontSize,
                letterSpacing = (-0.3).sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

private fun smartRepoMonogram(label: String): String {
    val clean = label.dropWhile { !it.isLetterOrDigit() }
    if (clean.isEmpty()) return "?"
    val first = clean[0]
    // 中日韩等表意文字单字信息密度高且字宽大，仅取首字
    if (first.code > 0x2E7F) return first.toString()
    val parts = clean.split('-', '_', '.', ' ').filter { it.isNotEmpty() }
    if (parts.size >= 2) {
        return "${parts[0][0].uppercaseChar()}${parts[1][0].uppercaseChar()}"
    }
    for (i in 0 until clean.lastIndex) {
        if (clean[i].isLowerCase() && clean[i + 1].isUpperCase()) {
            return "${first.uppercaseChar()}${clean[i + 1].uppercaseChar()}"
        }
    }
    return if (clean.length >= 2) {
        "${first.uppercaseChar()}${clean[1].lowercaseChar()}"
    } else {
        first.uppercaseChar().toString()
    }
}

private fun avatarGradient(seed: String): Pair<Color, Color> {
    val index = Math.floorMod(seed.hashCode(), AvatarPalette.size)
    return AvatarPalette[index]
}

/** Use the largest display slot as the allocation ceiling, including drawables without an intrinsic size. */
private fun Drawable.toImageBitmap(maxSizePx: Int): ImageBitmap {
    val sourceWidth = intrinsicWidth.takeIf { it > 0 } ?: maxSizePx
    val sourceHeight = intrinsicHeight.takeIf { it > 0 } ?: maxSizePx
    val scale = minOf(1f, maxSizePx.toFloat() / maxOf(sourceWidth, sourceHeight))
    val width = (sourceWidth * scale).roundToInt().coerceAtLeast(1)
    val height = (sourceHeight * scale).roundToInt().coerceAtLeast(1)
    val bitmap = createBitmap(width, height)
    val previousBounds = copyBounds()
    try {
        setBounds(0, 0, width, height)
        draw(Canvas(bitmap))
    } finally {
        bounds = previousBounds
    }
    return bitmap.asImageBitmap()
}
