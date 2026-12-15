package me.rerere.rikkahub.ui.components.glass

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.runtimeShaderEffect
import kotlin.math.max

/**
 * 液滴玻璃：先模糊，再用 [LiquidGlassRefractionShader] 做折射 / 色散 / 边缘高光 / 内阴影。
 *
 * ── Из чего это стекло собирает картинку ──
 *
 * Источник — два снапшота сцены (см. [SceneBackdrop]):
 *
 * 1. **`chrome`** — фон + прокручиваемый контент. Это капсулы, панель ввода, шторки: они лежат
 *    НАД контентом, и под ними действительно уезжает список — его излом и должен быть виден.
 * 2. **`page`** — только фон страницы. Это карточки и кнопки: они лежат В контенте, `chrome`
 *    для них был бы само-сэмплированием (в снапшоте — их же прошлый кадр), а под ними
 *    на самом деле фон, и его кромка и должна преломляться.
 *
 * Без снапшота (диалог в своём окне, API < 33, шейдер не скомпилировался) шейдер **не сэмплирует**:
 * только заливка + 1dp кромка + полоса света сверху + цветная кайма + внутренняя тень.
 * Это не преломление, а подсвеченная панель — и так и написано в ветке, без вранья.
 *
 * 各等级数值在 GlassLevels.kt，全部是纯函数，有单测覆盖；着色器的数学在 LiquidGlassShader.kt。
 */
val isLiquidGlassSupported: Boolean
    get() = glassSupportsRuntimeShader(Build.VERSION.SDK_INT)

/**
 * 记录「背景 + 滚动内容」快照（`SceneBackdrop.chrome` 的老入口，单快照时代留下的）。
 *
 * Новый код должен брать оба снапшота сразу — [rememberSceneBackdrop] и
 * [glassPageSource]/[glassChromeSource]. Этот вход остаётся, потому что он ничего не ломает:
 * у него одна роль — `chrome`.
 *
 * 调用方必须给它一个**真的会画东西**的节点，而且这个节点不能包含玻璃层自己：
 * 采样节点如果在快照里，就是自己采样自己。空的（或没被放置的）节点录出来的图层是透明的，
 * 折射和模糊都没有像素可采，玻璃看着就和没开一样。
 */
@Composable
fun rememberGlassBackdrop(): LayerBackdrop = rememberLayerBackdrop()

/** 把内容画进玻璃快照，配合 [Modifier.liquidGlass] 使用 */
fun Modifier.glassSource(backdrop: LayerBackdrop): Modifier = this.layerBackdrop(backdrop)

// 色散的两端。不是纯青/品红：玻璃边缘的色散是白光的溢出色，饱和度低一点才像折射而不是滤镜
private val DispersionCyan = Color(0xFF7DE8FF)
private val DispersionMagenta = Color(0xFFFF8BD4)

/**
 * 给任意表面铺玻璃：唯一的入口，[paint] 决定走哪条路径。
 *
 * - [GlassPaint.BACKDROP]：有背景快照 + API 33 + 形状是圆角矩形时，**真折射**。
 *   模糊和着色器在同一遍 renderEffect 链里（先模糊后折射，不多一次离屏），
 *   再加手绘的底色（[glassBodyLayer]：печать в собственных габаритах узла）。
 *   specular / 色散 / 内阴影 / кромка уже由着色器出，所以这里不再叠库的 Highlight /
 *   InnerShadow 元素——那两个各自是一遍 pass。
 * - [GlassPaint.BLUR]：没有快照（旧系统、或调用方只想要 haze 的模糊），
 *   只画手绘玻璃层，模糊交给外层的 `hazeBlur`。
 * - [GlassPaint.TINT]：完全不采样，只有底色 + 顶部亮带 + 内阴影 + кромка по дугам.
 *   这是「没有像素可采」时的诚实降级：独立 window 的弹窗、采样配额已经用完的层。
 *   `litOptics = true`（只有 [GlassTarget.PANEL] 会传）时，同一套 SDF 光路交给着色器算
 *   （见 GlassLitEffect.kt）：**仍然没有折射**，因为独立 window 里没有像素可采，
 *   但边缘的法线、specular、内阴影是弯的，拐角不再是两条直线。
 *   Карточки и кнопки в TINT больше не упираются: при API 33+ и наличии [SceneBackdrop.page]
 *   они сэмплируют фон под собой (см. [glassSurfaceFor]) — TINT остаётся их запасным путём.
 *
 * [edges] = false 时只铺底色，不画亮带/亮边/色散/折射。分组列表里相邻两行用它，
 * 否则每一行都自带一圈边，中间那些 2dp 的缝会变成一叠横线。
 *
 * Этот перегрузок — для больших поверхностей: он берёт слот из [LocalGlassLayerBudget] (три на экран).
 * Карточки и кнопки идут через [glassSurfaceInternal] напрямую, со своей квотой (см. `glassSurfaceFor`).
 */
@Composable
fun Modifier.glassSurface(
    backdrop: LayerBackdrop?,
    shape: Shape,
    level: Int,
    containerColor: Color,
    tintAlpha: Float = glassTintAlpha(level),
    paint: GlassPaint = GlassPaint.BACKDROP,
    edges: Boolean = true,
    litOptics: Boolean = false,
): Modifier = glassSurfaceInternal(
    backdrop = backdrop,
    shape = shape,
    level = level,
    containerColor = containerColor,
    tintAlpha = tintAlpha,
    paint = paint,
    edges = edges,
    litOptics = litOptics,
    // Полноэкранные поверхности считаются по общей квоте: капсула + капсула + ввод
    takesSamplingSlot = true,
    // И запас за краем им не нужен: они стоят у края экрана, показывать там нечего
    overdrawPadding = false,
)

/**
 * Тело [glassSurface], вынесенное ради двух вещей, которых нет в публичной сигнатуре:
 * откуда брать слот квоты и нужен ли записи запас по краям.
 *
 * [takesSamplingSlot] = false — вызывающий уже сам решил, что эта поверхность имеет право
 * сэмплировать (маленькая квота [LocalPageGlassLayerBudget]), и второй раз слот не забирает.
 *
 * [overdrawPadding] = true — записывать backdrop с полем за краями узла. Это нужно всему,
 * что стоит В контенте и физически нарезано на строки (группа карточек): у края записи
 * `blur` (TileMode.Clamp) повторяет крайний пиксель, и на каждом стыке строк появляется
 * размазанная полоса. С запасом размытие видит контекст за краем, и стык не читается.
 */
@Composable
internal fun Modifier.glassSurfaceInternal(
    backdrop: LayerBackdrop?,
    shape: Shape,
    level: Int,
    containerColor: Color,
    tintAlpha: Float,
    paint: GlassPaint,
    edges: Boolean,
    litOptics: Boolean,
    takesSamplingSlot: Boolean,
    overdrawPadding: Boolean,
    /**
     * Готовая оптика вместо `glassSpec(level)`.
     *
     * Нужна контролам: у них та же «стеклянность», но в разы более узкая (blur 2–3dp,
     * кромка 3–4dp) — см. [glassCompactSpec]. `null` = считать по уровню, как раньше.
     */
    specOverride: GlassSpec? = null,
    /** Множитель для кромки/каймы на ручной отрисовке (контролы: 1.5) */
    rimBoost: Float = 1f,
): Modifier {
    if (level <= 0 || paint == GlassPaint.NONE) return this
    // 想采样但拿不到快照/系统太老/着色器编译不过：退到手绘层，而不是什么都不画
    val wantsSample = paint == GlassPaint.BACKDROP && backdrop != null && isLiquidGlassSupported &&
        canRunLiquidGlassShader()
    if (!wantsSample) {
        // 没有快照但形状和光向都在：弹窗这类大面积表面走「只打光、不折射」的着色器。
        // 只在 2 级以上给：这一层要额外一张离屏缓冲（整块弹窗），1 级的薄玻璃不值这个价
        if (litOptics && edges && level >= GLASS_LIT_MIN_LEVEL) {
            val lit = rememberGlassLitShader(level)
            if (lit != null) {
                return glassLitRim(lit, shape).glassSurfaceOverlay(
                    shape = shape,
                    level = level,
                    tintColor = containerColor,
                    tintAlpha = tintAlpha,
                    edges = edges,
                    shaderOptics = true,
                )
            }
        }
        return glassSurfaceOverlay(
            shape = shape,
            level = level,
            tintColor = containerColor,
            tintAlpha = tintAlpha,
            edges = edges,
            rimBoost = rimBoost,
        )
    }
    // 采样层配额用完（一屏多个弹窗时就可能撞上）：同样退到手绘层，观感几乎不变
    if (takesSamplingSlot && !rememberGlassSamplingSlot()) {
        return glassSurfaceOverlay(
            shape = shape,
            level = level,
            tintColor = containerColor,
            tintAlpha = tintAlpha,
            edges = edges,
            rimBoost = rimBoost,
        )
    }

    val spec = remember(level, specOverride) { specOverride ?: glassSpec(level) }
    // SDF 只对圆角矩形有定义；别的形状不加着色器，宁可不折射
    val sdfSupported = shapeSupportsLiquidGlassSdf(shape)
    val shaderOptics = edges && sdfSupported

    // Сэмплирующая поверхность рисует записанный фон **прямоугольником записи**
    // (с запасом `padding`), а не по фигуре: у карточки в углах торчал бы размытый прямоугольник.
    // Клип ставим снаружи самого drawBackdrop и делаем его на канве, без отдельного слоя.
    val base = if (overdrawPadding) this.glassClipToShape(shape) else this

    return base.drawBackdrop(
        backdrop = backdrop!!,
        shape = { shape },
        effects = {
            if (overdrawPadding) {
                // Слой записи повторяет прямоугольник узла, а `blur` в этой библиотеке
                // работает с `TileMode.Clamp`: у края записи он повторяет крайний пиксель.
                // Для группы карточек, которая физически нарезана на строки, это даёт
                // размазанную полосу на каждом стыке. Контролам запас нужен по другой причине:
                // их blur 2–3dp при записи ровно в размер кнопки обрезается по контуру.
                // Минимум 2dp гарантирует, что размытие видит контекст за краем даже на 1-м уровне.
                // Порядок важен: `offset` в uniform'ах считается уже по новому padding.
                padding = max(spec.blurRadiusDp.dp.toPx() * 1.5f, 2.dp.toPx())
            }
            blur(radius = spec.blurRadiusDp.dp.toPx())
            if (shaderOptics) {
                val radii = liquidGlassCornerRadiiPx()
                if (radii != null) {
                    // 着色器实例按 key 缓存在节点的 RuntimeShaderCache 里：一次编译，之后每帧只改 uniform。
                    // key 必须跟着源码走——同一个 key 换了字符串是不会重新编译的。
                    runtimeShaderEffect(
                        key = LIQUID_GLASS_SHADER_KEY,
                        shaderString = LiquidGlassRefractionShader,
                        uniformShaderName = "content",
                    ) {
                        liquidGlassUniforms(
                            spec = spec,
                            widthPx = size.width,
                            heightPx = size.height,
                            paddingPx = padding,
                            radiiPx = radii,
                            density = density,
                        ).applyTo(this)
                    }
                }
            }
            // 折射会把底下压暗一点，提一点饱和度和对比补回来
            colorControls(brightness = 0.02f, contrast = 1.04f, saturation = 1.08f)
        },
        // 库的 Highlight / InnerShadow 各是一遍 pass，而且只有矩形/圆角矩形两种走法；
        // 这两样已经在着色器里按法线算了，这里显式关掉（默认值是开着的，不传就会多两层）
        highlight = null,
        shadow = null,
        innerShadow = null,
        // Тело больше НЕ рисуется здесь. `onDrawSurface` живёт в системе координат записи
        // (её начало — не узел, её размер — не узел): оттуда шла кромка во весь экран и
        // «кольцо» вокруг панели, вылезающее за скруглённые углы. Тело рисует [glassBodyLayer],
        // у которого DrawScope — габариты и канва самого модификатора.
        // Порядок не меняется: backdrop → тело → содержимое узла.
    ).glassBodyLayer(
        shape = shape,
        level = level,
        tintColor = containerColor,
        tintAlpha = tintAlpha,
        edges = edges,
        shaderOptics = shaderOptics,
        rimBoost = rimBoost,
    )
}

/**
 * Тело стекла — строго в габаритах узла.
 *
 * `drawWithCache` отдаёт DrawScope **этого** модификатора: `size` — размер узла, канва — его
 * координаты, и блок пересчитывается только при смене размера/формы/направления/плотности.
 * Path и параметры живут в кэше, кадр только рисует.
 *
 * Модификатор ставится **после** `drawBackdrop` в цепочке: `onDrawBehind` внутреннего узла
 * вызывается раньше содержимого, то есть тело ложится поверх записанного фона и под текстом.
 * Это ровно то место, где библиотека вызывает `onDrawSurface`, — только в честных координатах.
 */
private fun Modifier.glassBodyLayer(
    shape: Shape,
    level: Int,
    tintColor: Color,
    tintAlpha: Float,
    edges: Boolean,
    shaderOptics: Boolean,
    rimBoost: Float,
): Modifier {
    if (level <= 0) return this
    return this.drawWithCache {
        // Клип по узлу ставится внутри drawGlassBody; здесь — геометрия именно этого узла
        val path = glassPath(shape, size, layoutDirection, this)
        val paint = GlassBodyPaint(
            level = level,
            tintColor = tintColor,
            tintAlpha = tintAlpha,
            edges = edges,
            shaderOptics = shaderOptics,
            widthPx = size.width,
            heightPx = size.height,
            borderWidthPx = 1.dp.toPx(),
            rimBoost = rimBoost,
            cornerRadiiPx = cornerRadiiPx(shape, size, layoutDirection, this),
        )
        onDrawBehind { drawGlassBody(path, paint) }
    }
}

/**
 * Обрезать по форме всё, что рисует узел, — на канве, без отдельного графического слоя.
 *
 * `Modifier.clip` тоже подошёл бы, но он заводит RenderNode на каждый узел; здесь это десятки
 * карточек на экран. `drawWithCache` строит Path один раз на размер и дальше только спасает канву.
 */
private fun Modifier.glassClipToShape(shape: Shape): Modifier = drawWithCache {
    val path = glassPath(shape, size, layoutDirection, this)
    onDrawWithContent {
        val outer = this
        clipPath(path) { outer.drawContent() }
    }
}

/**
 * 老入口，等同于 [glassSurface] 的 `BACKDROP` 分支。
 *
 * 输入框和顶栏胶囊一直调它，保留是为了不改那两处的 call site。
 */
@Composable
fun Modifier.liquidGlass(
    backdrop: LayerBackdrop,
    shape: Shape,
    level: Int,
    containerColor: Color,
    tintAlpha: Float = glassTintAlpha(level),
): Modifier = glassSurface(
    backdrop = backdrop,
    shape = shape,
    level = level,
    containerColor = containerColor,
    tintAlpha = tintAlpha,
    paint = GlassPaint.BACKDROP,
)


/**
 * 外投影。必须画在**玻璃节点之外**：M3 的 Surface 内部会把整条修饰符链 clip 到形状上，
 * backdrop 自带的 Shadow 也在那层裁剪里，所以它在输入框上永远是看不见的。
 *
 * 放在 `.clip(shape)` 之前，投影由单独一层 graphicsLayer 画，不会被裁掉。
 */
fun Modifier.glassDropShadow(shape: Shape, level: Int): Modifier {
    if (level <= 0) return this
    val radius = glassShadowRadiusDp(level)
    val alpha = glassShadowAlpha(level)
    if (radius <= 0 || alpha <= 0f) return this
    return this.shadow(
        elevation = (radius * 0.5f).dp,
        shape = shape,
        clip = false,
        ambientColor = Color.Black.copy(alpha = alpha * 0.6f),
        spotColor = Color.Black.copy(alpha = alpha),
    )
}

/**
 * 手绘玻璃层：底色 + 顶部亮带（软）+ кромка по дугам + 底部内阴影。
 *
 * **没有折射**——只画不采样，所以哪儿都能用。API 33 以下贴在 haze 模糊上，就是
 * 「没有折射但确实是一块玻璃」；卡片 / 按钮 / 弹窗全靠它。
 *
 * Path, радиусы и параметры都放在 `drawWithCache` 里：键是**尺寸 + 形状**（`drawWithCache`
 * 在 size 变化时必然重跑），所以 путь 永远不会是上一个 размера. 已经铺好的渐变不重建。
 * （之前是每帧 `shape.createOutline()` 一次，FULL 档下屏上几十个气泡时这里就是纯粹的分配。）
 *
 * Всё рисование зажато в габаритах узла (`clipRect`) и в форме (`clipPath`), а кромка идёт
 * только по дугам скруглений — прямые стороны не обводятся. Рамки вокруг контейнера нет.
 *
 * [edges] = false：只铺底色。分组列表里相邻的行用它，不然每行一圈描边会把整组切成一叠横线。
 */
fun Modifier.glassSurfaceOverlay(
    shape: Shape,
    level: Int,
    tintColor: Color,
    tintAlpha: Float = glassTintAlpha(level),
    edges: Boolean = true,
    shaderOptics: Boolean = false,
    /** Множитель кромки: 1 = как было; контролам даётся 1.5 ([CONTROL_RIM_BOOST]) */
    rimBoost: Float = 1f,
): Modifier {
    if (level <= 0) return this
    return this.drawWithCache {
        val path = glassPath(shape, size, layoutDirection, this)
        val borderWidth = 1.dp.toPx()
        val paint = GlassBodyPaint(
            level = level,
            tintColor = tintColor,
            tintAlpha = tintAlpha,
            edges = edges,
            shaderOptics = shaderOptics,
            widthPx = size.width,
            heightPx = size.height,
            borderWidthPx = borderWidth,
            rimBoost = rimBoost,
            cornerRadiiPx = cornerRadiiPx(shape, size, layoutDirection, this),
        )
        onDrawBehind { drawGlassBody(path, paint) }
    }
}

/**
 * 玻璃表面的自发光部分。必须在 shape 的裁剪里画，否则圆角处会露出方角。
 *
 * 绘制顺序：底色 → 顶部 specular 亮带（软，被形状裁掉）→ 色散彩边 по дугам →
 * 1dp 亮边 по дугам → 底部内阴影。Прямые стороны не обводятся: рамка вокруг контейнера —
 * это ровно то, из-за чего интерфейс выглядел «обведённым».
 * [shaderOptics] = true 时 ручная часть не рисуется вовсе: кромку, specular, 色散 и 内阴影
 * уже посчитал着色器 по нормали, вторая линия поверх — это двойное кольцо и торчащие углы.
 */
fun DrawScope.drawGlassSurface(
    shape: Shape,
    level: Int,
    tintColor: Color,
    tintAlpha: Float = glassTintAlpha(level),
    edges: Boolean = true,
    shaderOptics: Boolean = false,
) {
    if (level <= 0) return
    drawGlassBody(
        path = glassPath(shape, size, layoutDirection, this),
        paint = GlassBodyPaint(
            level = level,
            tintColor = tintColor,
            tintAlpha = tintAlpha,
            edges = edges,
            shaderOptics = shaderOptics,
            widthPx = size.width,
            heightPx = size.height,
            borderWidthPx = 1.dp.toPx(),
            cornerRadiiPx = cornerRadiiPx(shape, size, layoutDirection, this),
        ),
    )
}

/** 一次玻璃层的全部绘制参数。预计算好之后可以在缓存里反复用，不用每帧读 level */
internal class GlassBodyPaint(
    val level: Int,
    val tintColor: Color,
    val tintAlpha: Float,
    edges: Boolean,
    shaderOptics: Boolean,
    val widthPx: Float,
    val heightPx: Float,
    val borderWidthPx: Float,
    /** Множитель кромки/каймы (контролы 1.5): рисуется один короткий контур на углах */
    rimBoost: Float = 1f,
    /**
     * Четыре радиуса скругления в px: `[TL, TR, BR, BL]`, либо `null` для нестандартной формы.
     *
     * Нужны, чтобы кромка рисовалась **только по дуге**. Обводка по всему периметру на
     * вытянутой панели — это две прямые линии во всю ширину, то есть «рамка», которой в
     * референсе нет.
     */
    val cornerRadiiPx: FloatArray? = null,
) {
    // 顶部亮带和底部内阴影共用同一档强度（改动前就是这么画的）；shaderOptics 时交给着色器，这里不出
    val specularAlpha: Float = if (edges && !shaderOptics) {
        (glassSpecularAlpha(level) * rimBoost).coerceIn(0f, 1f)
    } else {
        0f
    }
    // 描边只给手绘层，且 только на углах. С сэмплированием контур уже нарисовал着色器
    // (SDF по нормали) — вторая линия поверх него и есть то самое «кольцо» вокруг панели.
    val borderAlpha: Float = if (edges && !shaderOptics) glassBorderAlpha(level) else 0f
    val chromaticAlpha: Float = if (edges && !shaderOptics) {
        (glassChromaticAlpha(level) * rimBoost).coerceIn(0f, 1f)
    } else {
        0f
    }
}

/**
 * Дуги четырёх скруглений — единственное, по чему может идти кромка.
 *
 * Строится из радиусов и габаритов узла, а не из обводки всего `Path`: прямая сторона
 * вытянутой панели — это линия во всю ширину, то есть «рамка», которой в референсе нет.
 * `null` — радиусов нет (прямоугольник или нестандартный `Outline.Generic`): кромка не рисуется.
 */
private fun GlassBodyPaint.cornerArcs(): Path? {
    val radii = cornerRadiiPx ?: return null
    if (widthPx <= 0f || heightPx <= 0f) return null
    if (radii.all { it <= 0.5f }) return null
    val arcs = Path()
    fun arc(rect: Rect, startDegrees: Float) {
        if (rect.width <= 0f || rect.height <= 0f) return
        arcs.arcTo(rect, startDegrees, 90f, forceMoveTo = false)
    }
    val w = widthPx
    val h = heightPx
    arc(Rect(0f, 0f, radii[0] * 2f, radii[0] * 2f), 180f)                      // TL
    arc(Rect(w - radii[1] * 2f, 0f, w, radii[1] * 2f), 270f)                    // TR
    arc(Rect(w - radii[2] * 2f, h - radii[2] * 2f, w, h), 0f)                   // BR
    arc(Rect(0f, h - radii[3] * 2f, radii[3] * 2f, h), 90f)                     // BL
    return arcs
}

internal fun DrawScope.drawGlassBody(path: Path, paint: GlassBodyPaint) {
    if (paint.level <= 0) return
    val bodySize = Size(paint.widthPx, paint.heightPx)
    if (bodySize.width <= 0f || bodySize.height <= 0f) return
    val borderWidth = paint.borderWidthPx
    val cornerArcs = paint.cornerArcs()

    // Двойной клип: сначала габариты узла, потом — форма. Ничего не может уехать за край
    // даже если Path пришёл от формы, посчитанной на больший размер (именно так появлялась
    // «кромка во весь экран»).
    clipRect(left = 0f, top = 0f, right = bodySize.width, bottom = bodySize.height) {
        clipPath(path) {
            if (paint.tintAlpha > 0f) {
                drawRect(color = paint.tintColor.copy(alpha = paint.tintAlpha))
            }

            // 顶部一层从上往下淡出的光：玻璃「朝上」的那面反的是环境光。
            // Это диффузия, не линия: градиент гаснет до нуля и обрезан формой.
            if (paint.specularAlpha > 0f) {
                val band = max(bodySize.height * 0.55f, borderWidth * 6f)
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = paint.specularAlpha),
                        0.35f to Color.White.copy(alpha = paint.specularAlpha * 0.28f),
                        1f to Color.Transparent,
                        startY = 0f,
                        endY = band,
                    ),
                    topLeft = Offset.Zero,
                    size = Size(bodySize.width, band),
                )
            }

            // 色散彩边 — только по дугам: там преломление действительно разворачивает свет,
            // на прямой стороне это просто полоса краски.
            if (paint.chromaticAlpha > 0f && cornerArcs != null) {
                drawPath(
                    path = cornerArcs,
                    brush = Brush.horizontalGradient(
                        0f to DispersionCyan.copy(alpha = paint.chromaticAlpha),
                        0.5f to Color.Transparent,
                        1f to DispersionMagenta.copy(alpha = paint.chromaticAlpha),
                        startX = 0f,
                        endX = bodySize.width,
                    ),
                    style = Stroke(width = borderWidth * 2f),
                )
            }

            // 1dp 亮边, тоже только по дуге. Обводка центрирована на пути и обрезана формой,
            // поэтому берём двойную ширину — внутри остаётся ровно 1dp.
            if (paint.borderAlpha > 0f && cornerArcs != null) {
                drawPath(
                    path = cornerArcs,
                    color = Color.White.copy(alpha = paint.borderAlpha),
                    style = Stroke(width = borderWidth * 2f),
                )
            }

            // 底边的内阴影：贴着下面那圈压暗，玻璃才有厚度
            if (paint.specularAlpha > 0f) {
                val startY = bodySize.height * 0.7f
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to Color.Black.copy(alpha = paint.specularAlpha * 0.5f),
                        startY = startY,
                        endY = bodySize.height,
                    ),
                    topLeft = Offset(0f, startY),
                    size = Size(bodySize.width, bodySize.height - startY),
                )
            }
        }
    }
}

// Shape → Path。Outline 的三种情况都要认，否则自定义形状会直接抛异常
internal fun glassPath(
    shape: Shape,
    size: Size,
    layoutDirection: LayoutDirection,
    density: Density,
): Path {
    return when (val outline = shape.createOutline(size, layoutDirection, density)) {
        is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
        is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
        is Outline.Generic -> outline.path
    }
}

/**
 * Path 缓存的键。尺寸/方向/密度任何一项变了就得重建，其余时候直接复用。
 *
 * Это ровно тот набор, по которому инвалидируется `drawWithCache` в рендер-пути
 * (`glassBodyLayer` / `glassSurfaceOverlay`): сменился размер — сменился Path.
 * `shape` 按引用比（`Shape` 没有稳定的 equals），换了形状实例一定重建——那是每个组合建一次的事。
 */
internal data class GlassPathKey(
    val shape: Shape,
    val widthPx: Float,
    val heightPx: Float,
    val layoutDirection: LayoutDirection,
    val density: Float,
    val fontScale: Float,
)
