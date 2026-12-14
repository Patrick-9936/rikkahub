package me.rerere.rikkahub.ui.components.glass

import android.os.Build
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.RuntimeShader
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/*
 * 折射着色器 + 它的全部数值。
 *
 * 为什么是 Kotlin 字符串而不是 `res/raw/liquid_glass.agsl`：
 *
 * 1. 唯一能挂渲染效果的地方是 `BackdropEffectScope.() -> Unit`，它没有 `Context`、也不是 suspend
 *    （见 backdrop 2.0.2 的 DrawBackdropModifier：effects 只是个普通 lambda）。从 raw 读源码就得把
 *    Context 一层层塞进修饰符工厂，或者在 draw 里做一次 IO/缓存，纯属把简单问题复杂化。
 * 2. `aapt2` 对 raw 只是原样打包，**不会校验 AGSL 语法**，所以放 raw 并不能换来本地编译期检查。
 *    真正能验证的是下面这些纯函数（JVM 单测直接跑），语法错误只会在真机的 RuntimeShader 构造时炸，
 *    两种放法都一样。
 * 3. 库自己也是这么干的（`com.kyant.backdrop.internal.Shaders` 全是字符串），并且按 key 缓存
 *    （`RuntimeShaderCache.obtainRuntimeShader`），同一个 key 只编译一次。
 *
 * ── 物理约定 ──
 *
 * 形状用圆角矩形的解析 SDF。版面坐标 `coord` 是层纹理坐标，减去 `padding` 之后才是控件坐标，
 * 所以 uniform `offset = -padding` 就是这么来的（和库里的 lens 完全一致）。
 *
 * 法线 = SDF 梯度，指向形状外部。边缘位移沿法线**向内**（`coord - n * d`）：
 * 这是「玻璃边缘把背景往内挤」的凸面透镜模型——透镜边缘看到的其实是稍内侧的像。
 * 库里的 lens 也是同一个符号（`setFloatUniform("refractionAmount", -refractionAmount)`），
 * 这里保持一致，免得同一个应用里两种玻璃的弯折方向相反。
 */

/**
 * 固定的光照方向：从左上打过来（屏幕坐标 y 向下，所以 y 是负的）。
 *
 * 「固定」是有意的：真按环境光算就得读传感器，滚动时高光会抖。参考实现也是把光钉死，
 * 观感反而稳定。
 */
internal const val GLASS_LIGHT_X: Float = -0.42f
internal const val GLASS_LIGHT_Y: Float = -0.91f

/**
 * 从哪一级开始给「没有快照」的表面挂 lit 着色器。
 *
 * 那一层要多一张离屏缓冲（弹窗大小），1 级的薄玻璃只为一点点高光付这个价不划算；
 * 2 级起色散和 specular 才是肉眼可见的主角。
 */
internal const val GLASS_LIT_MIN_LEVEL: Int = 2

/** 折射 FBO 里边缘带可采样的最小宽度（px）：再窄就退化成 1px 描边，看不出「厚度」 */
internal const val MIN_RIM_WIDTH_PX: Float = 1.5f

/** RuntimeShader 的缓存 key。同一个 key 只编译一次，改字符串必须换 key */
internal const val LIQUID_GLASS_SHADER_KEY: String = "RikkaLiquidGlassRefraction"

/**
 * API 33（Tiramisu）才有 AGSL。抽成纯函数是为了在 JVM 上直接断言降级分支，
 * 不需要设备也不需要 `Build`。
 */
internal fun glassSupportsRuntimeShader(sdkInt: Int): Boolean =
    sdkInt >= Build.VERSION_CODES.TIRAMISU

// ─────────────────────────── 纯数学（单测覆盖） ───────────────────────────

/**
 * 到边缘的归一化深度：0 = 正好在描边上，1 = 已经比边缘带更深（内部）。
 *
 * `distanceFromEdgePx` 传 `-sd`（SDF 在形状内部为负）。
 */
internal fun glassRimRatio(distanceFromEdgePx: Float, rimWidthPx: Float): Float {
    if (rimWidthPx <= 0f) return 1f
    if (distanceFromEdgePx <= 0f) return 0f
    return (distanceFromEdgePx / rimWidthPx).coerceIn(0f, 1f)
}

/**
 * 边缘带的弯折剖面 `1 - sqrt(1 - x²)`（圆的弦长映射）。
 *
 * 取圆函数而不是线性：线性位移在边缘处会出现一条折线，圆函数在 `t=1` 处导数为 0，
 * 弯折是平滑并入内部的，肉眼看不出接缝。
 *
 * @param rimRatio [glassRimRatio] 的结果
 * @return 0..1，边缘 1、内部 0
 */
internal fun glassRefractionProfile(rimRatio: Float): Float {
    val t = rimRatio.coerceIn(0f, 1f)
    val x = 1f - t
    return 1f - sqrt((1f - x * x).coerceAtLeast(0f))
}

/** 实际位移的像素数：剖面 × 强度。边缘最大，比边缘带更深的地方为 0 */
internal fun glassRefractionOffsetPx(rimRatio: Float, refractionPx: Float): Float =
    glassRefractionProfile(rimRatio) * refractionPx.coerceAtLeast(0f)

/**
 * 每通道的色散偏移（px）。
 *
 * 只在边缘带最外侧才有意义：`(1-t)²` 让色散在离开边缘 1/3 边缘宽度处就基本消失。
 * 库里的写法是 `(x*y)/(halfW*halfH)`——一个对角线的条纹，跟真实折射无关；这里是**贴着轮廓**的一圈。
 */
internal fun glassDispersionOffsetPx(rimRatio: Float, dispersionPx: Float): Float {
    val rim = (1f - rimRatio.coerceIn(0f, 1f))
    return rim * rim * dispersionPx.coerceAtLeast(0f)
}

/**
 * specular 强度：`max(n·L, 0)^falloff`。
 *
 * 法线与光同向的边（左上）最亮，背光边是 0。falloff 越大高光越窄、越像镜面。
 */
internal fun glassSpecularGain(normalDotLight: Float, falloff: Float): Float {
    val d = normalDotLight.coerceIn(0f, 1f)
    if (d <= 0f) return 0f
    return d.pow(falloff.coerceAtLeast(1f))
}

/**
 * 内阴影强度：贴着内圈最深，往里按 [innerShadowRadiusPx] 衰减到 0。
 *
 * 平方衰减是为了让暗部集中在 1~2dp 内，线性会让整块玻璃发灰。
 */
internal fun glassInnerShadowGain(
    distanceFromEdgePx: Float,
    innerShadowRadiusPx: Float,
    strength: Float,
): Float {
    val radius = max(innerShadowRadiusPx, 0.001f)
    val t = (distanceFromEdgePx / radius).coerceIn(0f, 1f)
    val falloff = 1f - t
    return strength.coerceAtLeast(0f) * falloff * falloff
}

/**
 * 四角半径的顺序转换 + 钳制：AGSL 里是 `float4(TL, TR, BR, BL)`。
 *
 * `maxRadius` 钳到短边的一半，否则半径超过尺寸时 SDF 会算出负的圆角，边缘直接翻面。
 */
internal fun glassCornerRadiiPx(
    topStartPx: Float,
    topEndPx: Float,
    bottomEndPx: Float,
    bottomStartPx: Float,
    isLtr: Boolean,
    maxRadiusPx: Float,
): FloatArray {
    val cap = max(maxRadiusPx, 0f)
    val topLeft = if (isLtr) topStartPx else topEndPx
    val topRight = if (isLtr) topEndPx else topStartPx
    val bottomRight = if (isLtr) bottomEndPx else bottomStartPx
    val bottomLeft = if (isLtr) bottomStartPx else bottomEndPx
    return floatArrayOf(
        topLeft.coerceIn(0f, cap),
        topRight.coerceIn(0f, cap),
        bottomRight.coerceIn(0f, cap),
        bottomLeft.coerceIn(0f, cap),
    )
}

// ─────────────────────────── uniform 打包 ───────────────────────────

/**
 * 一次 draw 的全部 uniform。做成扁平的 data class 是为了能直接断言：
 * 单测不需要设备，也不需要构造 RuntimeShader。
 */
internal data class LiquidGlassUniforms(
    val widthPx: Float,
    val heightPx: Float,
    val offsetXPx: Float,
    val offsetYPx: Float,
    val radiusTopLeftPx: Float,
    val radiusTopRightPx: Float,
    val radiusBottomRightPx: Float,
    val radiusBottomLeftPx: Float,
    val rimWidthPx: Float,
    val refractionPx: Float,
    val dispersionPx: Float,
    val specularStrength: Float,
    val specularFalloff: Float,
    val lightX: Float,
    val lightY: Float,
    val innerShadowStrength: Float,
    val innerShadowRadiusPx: Float,
    val edgeDarken: Float,
) {
    /**
     * 名字必须和上面 AGSL 里的 `uniform` 一字不差。改一处就得改两处——
     * AGSL 不会报错，只是拿到 0（然后除零/系数全零，效果静默消失）。
     *
     * 两个重载（backdrop 的 RuntimeShader / Android 原生 RuntimeShader）共用这一份写入逻辑，
     * 免得两处名字漂移。
     */
    inline fun applyUniforms(
        set1: (name: String, value: Float) -> Unit,
        set2: (name: String, x: Float, y: Float) -> Unit,
        set4: (name: String, x: Float, y: Float, z: Float, w: Float) -> Unit,
    ) {
        set2("size", widthPx, heightPx)
        set2("offset", offsetXPx, offsetYPx)
        // 层纹理比控件大 2*padding，控件坐标 = 纹理坐标 - padding
        set4(
            "cornerRadii",
            radiusTopLeftPx,
            radiusTopRightPx,
            radiusBottomRightPx,
            radiusBottomLeftPx,
        )
        set1("rimWidth", rimWidthPx)
        set1("refraction", refractionPx)
        set1("dispersion", dispersionPx)
        set1("specularStrength", specularStrength)
        set1("specularFalloff", specularFalloff)
        set2("lightDir", lightX, lightY)
        set1("innerShadow", innerShadowStrength)
        set1("innerShadowRadius", innerShadowRadiusPx)
        set1("edgeDarken", edgeDarken)
    }

    /** backdrop 链里的 shader（`com.kyant.backdrop.RuntimeShader`） */
    fun applyTo(shader: RuntimeShader) = applyUniforms(
        set1 = { name, value -> shader.setFloatUniform(name, value) },
        set2 = { name, x, y -> shader.setFloatUniform(name, x, y) },
        set4 = { name, x, y, z, w -> shader.setFloatUniform(name, x, y, z, w) },
    )

    /**
     * 不要位移、不要色散，只留边缘 specular / 内阴影 / 压暗。
     *
     * 用在没有背景快照的表面（弹窗、对话框）上：那里没有像素可采，
     * 但边缘的形状、法线和固定光向都还在——「有厚度的玻璃」不需要采样也能成立。
     */
    fun withoutRefraction(): LiquidGlassUniforms = copy(refractionPx = 0f, dispersionPx = 0f)
}

/**
 * 等级 + 实测尺寸 → uniform。
 *
 * `radiiPx` 是 `floatArrayOf(TL, TR, BR, BL)`；`density` 只用来把 dp 参数换成 px，
 * 传 float 而不是 Density 是为了单测能直接调。
 */
internal fun liquidGlassUniforms(
    spec: GlassSpec,
    widthPx: Float,
    heightPx: Float,
    paddingPx: Float,
    radiiPx: FloatArray,
    density: Float,
): LiquidGlassUniforms {
    val rimWidth = max(spec.refractionHeightDp * density, MIN_RIM_WIDTH_PX)
        .coerceAtMost(glassRimWidthCapPx(widthPx, heightPx))
    return LiquidGlassUniforms(
        widthPx = widthPx,
        heightPx = heightPx,
        // 层纹理比控件大 2*padding，控件坐标 = 纹理坐标 - padding
        offsetXPx = -paddingPx,
        offsetYPx = -paddingPx,
        radiusTopLeftPx = radiiPx.getOrElse(0) { 0f },
        radiusTopRightPx = radiiPx.getOrElse(1) { 0f },
        radiusBottomRightPx = radiiPx.getOrElse(2) { 0f },
        radiusBottomLeftPx = radiiPx.getOrElse(3) { 0f },
        rimWidthPx = rimWidth,
        // 位移大于短边的一半会采到形状另一侧，画面直接翻面；钳住保证最坏情况只是「糊」
        refractionPx = (spec.refractionAmountDp * density)
            .coerceAtMost(glassRimWidthCapPx(widthPx, heightPx)),
        dispersionPx = spec.dispersionAmountDp * density,
        specularStrength = spec.specularAlpha,
        specularFalloff = spec.specularFalloff,
        lightX = GLASS_LIGHT_X,
        lightY = GLASS_LIGHT_Y,
        innerShadowStrength = spec.innerShadowAlpha,
        innerShadowRadiusPx = max(spec.innerShadowRadiusDp * density, 0f),
        edgeDarken = spec.edgeDarkenAlpha,
    )
}

// ─────────────────────────── 形状 → 半径 ───────────────────────────

/**
 * 形状 → 四角半径（px），`floatArrayOf(TL, TR, BR, BL)`。
 *
 * 只认两种形状：圆角矩形 SDF 对别的形状没有定义。返回 null 时调用方**不能**硬上 shader，
 * 而是退回「模糊 + 手绘玻璃层」——宁可少一层折射，也不能画出一圈错的边。
 *
 * 两条渲染路径（backdrop 链 / graphicsLayer 的 lit 层）共用这一份转换。
 */
internal fun cornerRadiiPx(
    shape: Shape,
    sizePx: Size,
    layoutDirection: LayoutDirection,
    density: Density,
): FloatArray? {
    val maxRadius = sizePx.minDimension / 2f
    return when (shape) {
        is AbsoluteRoundedCornerShape -> glassCornerRadiiPx(
            topStartPx = shape.topStart.toPx(sizePx, density),
            topEndPx = shape.topEnd.toPx(sizePx, density),
            bottomEndPx = shape.bottomEnd.toPx(sizePx, density),
            bottomStartPx = shape.bottomStart.toPx(sizePx, density),
            isLtr = true, // 绝对半径与方向无关
            maxRadiusPx = maxRadius,
        )

        is CornerBasedShape -> glassCornerRadiiPx(
            topStartPx = shape.topStart.toPx(sizePx, density),
            topEndPx = shape.topEnd.toPx(sizePx, density),
            bottomEndPx = shape.bottomEnd.toPx(sizePx, density),
            bottomStartPx = shape.bottomStart.toPx(sizePx, density),
            isLtr = layoutDirection != LayoutDirection.Rtl,
            maxRadiusPx = maxRadius,
        )

        else -> null
    }
}

/** `BackdropEffectScope` 本身就是 Density + size + layoutDirection，直接借用同一份转换 */
internal fun BackdropEffectScope.liquidGlassCornerRadiiPx(): FloatArray? =
    cornerRadiiPx(shape, size, layoutDirection, this)

// ─────────────────────────── AGSL ───────────────────────────

/**
 * 一遍 pass 干完：折射 + 色散 + 边缘 specular + 内阴影 + 边缘压暗。
 *
 * 输入是上一步渲染链的产物（先 `blur` 再本 shader，所以采样到的是模糊后的背景）。
 * 内部（离边缘超过 `rimWidth` 的区域）直接 `return content.eval(coord)`，不花任何采样。
 *
 * 采样次数：内部 1 次，边缘没有色散时 1 次，有色散时 3 次（R / 基准 / B）。
 * 库里的 lens 有色散版本要 7 次，这是同一个效果下更省的写法。
 */
@Suppress("MaxLineLength")
internal val LiquidGlassRefractionShader: String = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float rimWidth;
uniform float refraction;
uniform float dispersion;
uniform float specularStrength;
uniform float specularFalloff;
uniform float2 lightDir;
uniform float innerShadow;
uniform float innerShadowRadius;
uniform float edgeDarken;

float radiusAt(float2 centered, float4 radii) {
    if (centered.x >= 0.0) {
        if (centered.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (centered.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, float2(0.0, 0.0)) + float2(0.0001, 0.0001));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

float circleMap(float x) {
    return 1.0 - sqrt(max(0.0, 1.0 - x * x));
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    if (rimWidth <= 0.0 || min(halfSize.x, halfSize.y) <= 0.0) {
        return content.eval(coord);
    }

    float2 centered = (coord + offset) - halfSize;
    float radius = min(radiusAt(centered, cornerRadii), min(halfSize.x, halfSize.y));
    float sd = sdRoundedRect(centered, halfSize, radius);

    // Outside (clipped away anyway) and the interior pass through untouched:
    if (sd >= 0.0) {
        return content.eval(coord);
    }
    float t = clamp(-sd / rimWidth, 0.0, 1.0);
    if (t >= 1.0) {
        return content.eval(coord);
    }

    // Outward normal = SDF gradient. A larger radius in the corners keeps the normal
    // turning smoothly; with the exact radius it snaps to 45 degrees and the highlight kinks.
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 normal = normalize(gradSdRoundedRect(centered, halfSize, gradRadius) + float2(0.0001, 0.0001));

    // Displace inward: a convex bevel shows the image slightly inside its own edge.
    float profile = circleMap(1.0 - t);
    float2 refractedCoord = coord - normal * (profile * refraction);

    half4 color = content.eval(refractedCoord);
    if (dispersion > 0.5) {
        // Dispersion lives in the outermost rim only, symmetric along the normal: R in, B out.
        float rimProx = 1.0 - t;
        float2 spread = normal * (dispersion * rimProx * rimProx);
        color = half4(
            content.eval(refractedCoord - spread).r,
            color.g,
            content.eval(refractedCoord + spread).b,
            color.a
        );
    }

    // Specular: n dot fixed light dir, narrowed by (1-t)^2.5 into a line hugging the contour.
    float2 lightDirN = normalize(lightDir);
    float ndl = clamp(dot(normal, lightDirN), 0.0, 1.0);
    float rimProx2 = 1.0 - t;
    float spec = pow(ndl, max(specularFalloff, 1.0)) * specularStrength * pow(rimProx2, 2.5);

    // Inner shadow: darkest at the rim, falls off over innerShadowRadius.
    float shadowT = clamp((rimWidth * t) / max(innerShadowRadius, 0.001), 0.0, 1.0);
    float shadowFalloff = 1.0 - shadowT;
    float shadow = innerShadow * shadowFalloff * shadowFalloff;

    // Edge darkening: the bevel reads thicker and darker than the face.
    float darken = 1.0 - edgeDarken * pow(rimProx2, 3.0);

    // Blend in float explicitly: no implicit half/float promotion to guess about,
    // no banding in the dark areas.
    float3 baseRgb = float3(float(color.r), float(color.g), float(color.b));
    float3 rgb = baseRgb * darken * (1.0 - shadow) + float3(spec, spec, spec);
    return half4(rgb, float(color.a));
}
""".trimIndent()

/** SDF 只认圆角矩形；其他形状（Generic outline）老老实实说「不支持」，调用方退到模糊 + 手绘层 */
internal fun shapeSupportsLiquidGlassSdf(shape: androidx.compose.ui.graphics.Shape): Boolean =
    shape is CornerBasedShape || shape is AbsoluteRoundedCornerShape

/** 边缘带不能超过短边的一半，否则整块玻璃都在弯折，看起来像被压扁了 */
internal fun glassRimWidthCapPx(widthPx: Float, heightPx: Float): Float =
    min(widthPx, heightPx) / 2f
