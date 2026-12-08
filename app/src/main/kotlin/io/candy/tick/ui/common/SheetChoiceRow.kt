package io.candy.tick.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val SheetChoiceRowShape = RoundedCornerShape(CandyRadius.Inner)

@Composable
internal fun SheetChoiceRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    titleColor: Color = MiuixTheme.colorScheme.onSurface,
    summary: String? = null,
    startAction: @Composable (() -> Unit)? = null,
    endActions: @Composable (RowScope.() -> Unit)? = null,
) {
    val motionEnabled = rememberMotionEnabled()
    BasicComponent(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(SheetChoiceRowShape)
            // 副标题到达时行高变化走 150 微档动画：标题位移从瞬跳变为平滑过渡
            // （分支选择器逐条到达的日期副标题曾「主标题跳一下」，真机反馈）
            .then(if (motionEnabled) Modifier.animateContentSize(tween(Motion.MICRO)) else Modifier)
            .then(modifier),
        title = title,
        titleColor = BasicComponentDefaults.titleColor(color = titleColor),
        summary = summary,
        startAction = startAction?.let { action ->
            {
                // end=4dp 配合 BasicComponent 默认 8dp 凑齐 12dp 图文间距（与设置页/详情更多浮层统一）
                androidx.compose.foundation.layout.Box(Modifier.padding(end = 4.dp)) {
                    action()
                }
            }
        },
        endActions = endActions,
        onClick = onClick,
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = if (summary == null) 12.dp else 8.dp),
    )
}

@Composable
internal fun OptionRow(label: String, selected: Boolean, summary: String? = null, onClick: () -> Unit) {
    val scheme = MiuixTheme.colorScheme
    val selectedFill = sheetSelectedRowColor()
    val selectedBorder = sheetSelectedRowBorderColor()
    val selectedAccent = sheetSelectedAccentColor()
    val motionEnabled = rememberMotionEnabled()
    val dur = if (motionEnabled) Motion.MICRO else 0
    val rowBg by animateColorAsState(
        targetValue = if (selected) selectedFill else selectedFill.copy(alpha = 0f),
        animationSpec = tween(dur),
        label = "optionRowBg",
    )
    val rowBorder by animateColorAsState(
        targetValue = if (selected) selectedBorder else Color.Transparent,
        animationSpec = tween(dur),
        label = "optionRowBorder",
    )
    val titleColor by animateColorAsState(
        targetValue = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
        animationSpec = tween(dur),
        label = "optionRowTitle",
    )
    SheetChoiceRow(
        title = label,
        titleColor = titleColor,
        summary = summary,
        onClick = onClick,
        modifier = Modifier
            .background(rowBg, SheetChoiceRowShape)
            .then(
                if (rowBorder.alpha > 0.001f) {
                    Modifier.border(CandyStroke.Hairline, rowBorder, SheetChoiceRowShape)
                } else Modifier,
            )
            .semantics { this.selected = selected },
        endActions = {
            if (selected) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_check_circle),
                    contentDescription = null,
                    tint = selectedAccent,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
    )
}
