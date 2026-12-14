package me.rerere.rikkahub.ui.components.glass

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer

/*
 * 没有背景快照时的那一路着色器：「被光照到的玻璃」，不是折射。
 *
 * ── 为什么这里没有采样 ──
 *
 * 底部弹窗、对话框跑在**独立的 window** 里。页面那棵树的 `LayerBackdrop` 快照跨 window 采不到像素，
 * `graphicsLayer { renderEffect }` 也只拿得到自己这个节点画出来的东西（窗口本身是透明的），
 * 所以这里根本没有「背景」可以弯折。硬采样只会采到一片空，观感是「玻璃没开」。
 *
 * 于是这个分支只做**不需要像素**的部分，而它们恰好占了「像玻璃」的一大半：
 * 边缘的法线、固定光向的 specular、按 SDF 算的内阴影、侧壁压暗——一遍 pass，一次性画完。
 *
 * 卡片和按钮**不走这里**：у них есть настоящий источник — [SceneBackdrop.page] (фон под контентом),
 * см. `glassSurfaceFor`. Здесь они оказываются только когда снапшота нет (чужое окно, API < 33) —
 * это честная деградация, а не «так и задумано».
 *
 * 全部内容都在 API 33+ 才有意义（AGSL），低版本直接返回原修饰符，不抛异常。
 */

/**
 * 编译一次，进程内共享结论。
 *
 * 着色器语法错误在真机上表现为 `RuntimeShader` 构造抛异常。如果第一次编译发生在某个节点的
 * draw 里，就是「每根胶囊每帧崩一次」；所以先在这里试编译一次，失败就**整体退回手绘玻璃层**——
 * 界面变丑，但不砖。编译是 CPU 侧 SkSL，几毫秒，只做一次。
 */
private val liquidShaderCompiles: Boolean by lazy {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        false
    } else {
        runCatching { RuntimeShader(LiquidGlassRefractionShader) }.isSuccess
    }
}

/** 能不能走真折射：API 33+ 且这个进程里着色器确实编译得过 */
internal fun canRunLiquidGlassShader(): Boolean = liquidShaderCompiles

/**
 * 一个 lit 层的着色器 + render effect。
 *
 * uniform 是跟着 shader 实例走的，所以面板之间**不能共用**：两个对话框会互相覆盖对方的光向和尺寸。
 */
internal class GlassLitShader(
    val shader: RuntimeShader,
    val effect: androidx.compose.ui.graphics.RenderEffect,
    val spec: GlassSpec,
)

/**
 * 按等级拿一个 lit 着色器；拿不到（旧系统 / 编译失败）返回 null，调用方继续走手绘层。
 *
 * `remember(level)`：等级不变时只编译一次、只建一个 RenderEffect，绝不每帧新建。
 */
@Composable
internal fun rememberGlassLitShader(level: Int): GlassLitShader? {
    if (level <= 0 || !canRunLiquidGlassShader()) return null
    val spec = remember(level) { glassSpec(level) }
    return remember(level) {
        runCatching {
            val shader = RuntimeShader(LiquidGlassRefractionShader)
            val effect = RenderEffect
                .createRuntimeShaderEffect(shader, "content")
                .asComposeRenderEffect()
            GlassLitShader(shader = shader, effect = effect, spec = spec)
        }.getOrNull()
    }
}

/**
 * 把 lit 着色器挂到这一层上。
 *
 * 位置很关键：`graphicsLayer` 在**外**、`drawBehind` 在**内**。着色器的输入 `content` 就是
 * 这层里已经画好的东西（底色 + 文字 + 亮边），shader 在内部原样透传、只在贴着轮廓的一圈上加光，
 * 所以文字不会被抹掉——位移和色散已经由 `withoutRefraction()` 清零，这一层不采样。
 *
 * 每帧真正发生的只是十几次 `setFloatUniform`（没有分配、没有编译）。
 * 尺寸和方向从 `DrawScope` 现取，不依赖 `GraphicsLayerScope` 有没有暴露 size。
 */
internal fun Modifier.glassLitRim(lit: GlassLitShader, shape: Shape): Modifier = this
    .graphicsLayer {
        // 和 backdrop 的离屏层保持一致：先合成到自己的缓冲，再带着效果画出来
        compositingStrategy = CompositingStrategy.Offscreen
        renderEffect = lit.effect
    }
    .drawBehind {
        val radii = cornerRadiiPx(shape, size, layoutDirection, this) ?: return@drawBehind
        liquidGlassUniforms(
            spec = lit.spec,
            widthPx = size.width,
            heightPx = size.height,
            // lit 分支没有 backdrop 层，也就没有 padding：纹理坐标就是控件坐标
            paddingPx = 0f,
            radiiPx = radii,
            density = density,
        ).withoutRefraction().applyUniforms(
            set1 = { name, value -> lit.shader.setFloatUniform(name, value) },
            set2 = { name, x, y -> lit.shader.setFloatUniform(name, x, y) },
            set4 = { name, x, y, z, w -> lit.shader.setFloatUniform(name, x, y, z, w) },
        )
    }
