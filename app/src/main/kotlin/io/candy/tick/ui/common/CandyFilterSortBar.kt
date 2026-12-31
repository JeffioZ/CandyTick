package io.candy.tick.ui.common

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.LabelStrongStyle
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.pressable

/**
 * 统一的「筛选 + 排序 + 可选右侧扩展操作」紧凑工具条：
 * 供商店「全部已安装」与组件分析「应用列表」共用，保证 48dp 无障碍触控热区、
 * 大字号（1.3x–1.5x）安全省略与一致的按压下沉反馈。
 */
@Composable
internal fun CandyFilterSortBar(
    filterLabel: String,
    filterCount: Int?,
    filterCustomized: Boolean,
    filterContentDescription: String,
    onFilterClick: () -> Unit,
    showSort: Boolean = true,
    sortLabel: String = "",
    sortAscending: Boolean = true,
    sortCustomized: Boolean = false,
    sortContentDescription: String = "",
    onSortClick: () -> Unit = {},
    horizontalPadding: Dp = 0.dp,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val indication = LocalIndication.current

    val filterPress = remember { MutableInteractionSource() }
    val filterBg = if (filterCustomized) scheme.primaryContainer else scheme.surfaceContainerHigh
    val filterFg = if (filterCustomized) scheme.onPrimaryContainer else scheme.onBackgroundVariant

    val sortPress = remember { MutableInteractionSource() }
    val sortBg = if (sortCustomized) scheme.primaryContainer else scheme.surfaceContainerHigh
    val sortFg = if (sortCustomized) scheme.onPrimaryContainer else scheme.onBackgroundVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(compactTouchHeightModifier(36.dp))
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = if (trailingContent != null) Modifier.weight(1f) else Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .heightIn(min = 48.dp)
                    .semantics(mergeDescendants = true) { contentDescription = filterContentDescription }
                    .clickable(
                        interactionSource = filterPress,
                        indication = null,
                        role = Role.Button,
                        onClick = onFilterClick,
                    ),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(
                    modifier = Modifier
                        .then(if (motion) Modifier.pressable(filterPress, SinkFeedback()) else Modifier)
                        .squircleSurface(color = filterBg, cornerRadius = CandyRadius.Control)
                        .indication(filterPress, indication)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = filterLabel,
                        style = LabelStrongStyle,
                        color = filterFg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (filterCount != null) {
                        Text(
                            text = filterCount.toString(),
                            style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                            color = filterFg.copy(alpha = 0.78f),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_down),
                        contentDescription = null,
                        tint = filterFg.copy(alpha = 0.78f),
                        modifier = Modifier.size(13.dp),
                    )
                }
            }

            if (showSort) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics(mergeDescendants = true) { contentDescription = sortContentDescription }
                        .clickable(
                            interactionSource = sortPress,
                            indication = null,
                            role = Role.Button,
                            onClick = onSortClick,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .then(if (motion) Modifier.pressable(sortPress, SinkFeedback()) else Modifier)
                            .squircleSurface(color = sortBg, cornerRadius = CandyRadius.Control)
                            .indication(sortPress, indication)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_sort),
                            contentDescription = null,
                            tint = sortFg,
                            modifier = Modifier
                                .size(14.dp)
                                .graphicsLayer { rotationX = if (sortAscending) 180f else 0f },
                        )
                        Text(
                            text = sortLabel,
                            style = LabelStrongStyle,
                            color = sortFg,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        trailingContent?.invoke(this)
    }
}
