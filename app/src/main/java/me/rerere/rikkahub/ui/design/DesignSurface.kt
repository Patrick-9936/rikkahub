package me.rerere.rikkahub.ui.design

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * 表面的一致性入口：颜色、形状、材料、描边、阴影一次给全。
 *
 * 它就是原来那对「`Surface(color = …)` + `Modifier.glassSurfaceFor(…)`」的替代品 ——
 * 那两行必须成对出现，谁少写一行就得到「玻璃开着但这儿没有」或者「底色透明了但没人画」。
 * 这里只有一次调用，没有第二个地方可以忘。
 *
 * `tonalElevation = 0.dp`：M3 的 `Surface` 默认就是 0，显式写出来是为了这个函数的行为
 * 不再随 Material 版本变化。阴影要开的话走 [SurfaceSpec.dropShadow]，由渲染器在裁剪之前画。
 */
@Composable
fun DesignSurface(
    spec: SurfaceSpec,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val design = LocalDesign.current
    Surface(
        modifier = design.surfaces.decorate(modifier, spec),
        shape = spec.shape,
        color = design.surfaces.colorFor(spec),
        tonalElevation = 0.dp,
        content = content,
    )
}

/**
 * 低层入口：不能包 `Surface` 的地方（`Box`、`ListItem`、自己拼的 modifier 链）。
 *
 * 只给材料层，底色要另外用 [designSurfaceColor] 拿 —— 两个一起用效果才等于 [DesignSurface]。
 */
@Composable
fun Modifier.designSurface(spec: SurfaceSpec): Modifier =
    LocalDesign.current.surfaces.decorate(this, spec)

/** 表面的底色。材料自己铺底时是 [Color.Transparent]。 */
@Composable
fun designSurfaceColor(spec: SurfaceSpec): Color =
    LocalDesign.current.surfaces.colorFor(spec)
