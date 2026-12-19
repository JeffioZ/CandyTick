package io.candy.tick.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

/** 当前生效的液态玻璃效果状态（用户偏好开启 且 系统支持 AGSL RuntimeShader / Android 13+） */
val LocalGlassEffectEnabled = staticCompositionLocalOf { false }

/**
 * 根页面内容采集层：供挂在根 Scaffold 的全应用浮层（GlassBottomSheet / GlassDialog）采样。
 * 关闭玻璃效果或设备不支持时为 null，弹层自动回退为不透明容器色，零离屏缓冲开销。
 */
val LocalRootBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** 当前设备是否支持 miuix-glass 所需的 AGSL RuntimeShader（Android 13 / API 33+） */
fun isGlassEffectSupported(): Boolean = isRuntimeShaderSupported()

/** 按需创建页面级 LayerBackdrop；关闭时不创建离屏图层 */
@Composable
fun rememberOptionalGlassBackdrop(
    enabled: Boolean = LocalGlassEffectEnabled.current,
): LayerBackdrop? = if (enabled) rememberLayerBackdrop() else null

/** 条件挂载 Backdrop 采集修饰符；null 时零开销透传 */
fun Modifier.captureGlassBackdrop(backdrop: LayerBackdrop?): Modifier =
    if (backdrop != null) this.layerBackdrop(backdrop) else this
