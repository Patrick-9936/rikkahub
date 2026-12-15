package me.rerere.rikkahub.ui.design

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rerere.rikkahub.ui.components.glass.GlassPaint
import me.rerere.rikkahub.ui.components.glass.GlassPolicy
import me.rerere.rikkahub.ui.components.glass.GlassTarget
import me.rerere.rikkahub.ui.components.glass.glassSurfaceFor
import me.rerere.rikkahub.ui.components.glass.rememberGlassPolicy
import me.rerere.rikkahub.ui.theme.LocalLiquidGlassBackdrop
import kotlin.math.roundToInt

/*
 * ── 为什么需要这一层 ──
 *
 * `ModalBottomSheet` 和 `Dialog` 跑在**独立的 window** 里（M3 的 `ModalBottomSheetDialog` 就是
 * 一个 `ComponentDialog`）。页面的 `LayerBackdrop` 记的是页面那棵子树画出来的像素，
 * 另一个 window 既看不到它、坐标系也对不上，所以玻璃策略只能诚实地降级成 `TINT`：
 * 一块被遮罩压暗的毛玻璃，没有折射、没有色散。
 *
 * 这个宿主把浮层放回**同一个 window**：scrim、面板、拖拽、返回键全在页面自己的组合里，
 * 于是面板拿到的 `layerBackdrop` 就是页面本体 —— 玻璃第一次能真的采样它下面那层内容。
 *
 * ── 追加，不替换 ──
 *
 * 宿主是**追加**的：没有 `OverlayHost` 时所有调用方走原来的路（`Dialog` / `ModalBottomSheet`），
 * 一像素都不变。把宿主接到组合根上（见 [OverlayHost] 的注释），浮层才开始走这里。
 *
 * ── 为什么浮层能盖住整屏 ──
 *
 * 浮层不在调用点画，而在宿主那里画。这不是洁癖：`GlassModalBottomSheet` 的调用点有 49 处，
 * 有的在 `Scaffold` 的 bottomBar 里、有的在 `Column` 末尾、有的在 `weight(1f)` 后面 ——
 * 那些位置 `fillMaxSize()` 拿到的根本不是整屏，画出来的 scrim 只盖住一条。把内容交给
 * 组合根执行，位置和 z 序才和被替换掉的 window 版本等价。
 */

/** scrim 的不透明度。和 M3 底部弹窗的默认遮罩一致，所以换过来看不出差别。 */
private const val OVERLAY_SCRIM_ALPHA: Float = 0.32f

/** 拖过面板高度的这个比例就关掉 */
private const val OVERLAY_DISMISS_FRACTION: Float = 0.28f

/** 轻扫的判定：像素 / 秒。距离不够但甩得够快也能关 */
private const val OVERLAY_DISMISS_VELOCITY: Float = 1000f

/** 进场 / 退场时长 */
private const val OVERLAY_ENTER_MS: Int = 220
private const val OVERLAY_EXIT_MS: Int = 160

/**
 * 面板底色的密度，用在**没有真背景可采样**的时候。
 *
 * 0.97 — 和菜单同一档（`MENU_BACKDROP_ALPHA`）：再低的透明度，底下页面的文字就会从
 * 条目之间透出来，读起来不是玻璃，是坏掉的界面。剩下 3% 只为了让面板不像一张贴纸。
 * 真有快照（能折射）时这个值不参与：那条路上的色层由快照加玻璃本身负责。
 */
private const val PANEL_BACKDROP_ALPHA: Float = 0.97f

/**
 * 一个挂在同一 window 里的浮层槽位。
 *
 * 槽位里存的是**可组合 lambda**，由宿主在自己的组合里执行 —— 于是浮层内容真正的位置是
 * 组合根，而不是调用点（理由见文件头的注释）。
 */
@Stable
class OverlaySlot internal constructor() {
    internal val body = mutableStateOf<(@Composable () -> Unit)?>(null)
}

/**
 * 浮层宿主的登记簿。
 *
 * 用 `mutableStateListOf` 而不是普通 list：加一层 / 减一层要能让宿主重组，
 * 否则第二个浮层之后的所有浮层都不会出现。
 *
 * 顺序就是 z 序：后登记的画在上面。`BackHandler` 也一样 —— 组合靠后的先注册，
 * 所以返回键永远先被最上面那层吃掉。
 */
@Stable
class OverlayHostState {
    private val registered = mutableStateListOf<OverlaySlot>()

    internal val slots: List<OverlaySlot> get() = registered

    /** 现在有没有浮层挂着。调试和测试要看得见；界面逻辑不该依赖它。 */
    val isActive: Boolean get() = registered.isNotEmpty()

    internal fun attach(slot: OverlaySlot) {
        if (!registered.contains(slot)) registered.add(slot)
    }

    internal fun detach(slot: OverlaySlot) {
        registered.remove(slot)
    }
}

/**
 * 最近的浮层宿主。null = 这根组合根还没接宿主，调用方必须走老路。
 */
val LocalOverlayHost = compositionLocalOf<OverlayHostState?> { null }

@Composable
fun rememberOverlayHostState(): OverlayHostState = remember { OverlayHostState() }

/**
 * 浮层宿主：把 [content] 画在下面，把所有登记过的浮层画在上面。
 *
 * 接在组合根、主题**里面**：
 *
 * ```
 * RikkahubTheme {
 *     OverlayHost {
 *         AppRoutes()
 *     }
 * }
 * ```
 *
 * 位置不对就会有个体面的失败：接在主题外面 → 浮层读不到 `LocalAppearance`；
 * 接在 `AppRoutes` 里面 → 只盖得住当前页面那一层；
 * 接在页面自己的 `layerBackdrop` 记录层里面 → 面板会采样到它自己，玻璃变成一块自己上一帧。
 */
@Composable
fun OverlayHost(
    modifier: Modifier = Modifier,
    state: OverlayHostState = rememberOverlayHostState(),
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalOverlayHost provides state, content = content)
        // 读 slots 就是订阅：加一层会让这里重组，新浮层才画得出来
        val slots = state.slots
        for (slot in slots) {
            key(slot) {
                slot.body.value?.invoke()
            }
        }
    }
}

/**
 * 登记一个浮层，并让它的内容跟着调用方一起重组。
 *
 * 登记放在 `DisposableEffect` 里：调用方离开组合 = 浮层消失，不需要调用方记得清理。
 * 内容放在 `mutableStateOf` 里、每次重组用 `SideEffect` 换掉：浮层里的状态（拖拽位移、
 * 进场进度）由宿主那次组合持有，所以调用方重组不会把动画重置回第一帧。
 */
@Composable
private fun OverlaySlotContent(
    host: OverlayHostState,
    body: @Composable () -> Unit,
) {
    val slot = remember(host) { OverlaySlot() }
    SideEffect { slot.body.value = body }
    DisposableEffect(host, slot) {
        host.attach(slot)
        onDispose { host.detach(slot) }
    }
}

/** 面板贴哪条边。底部弹窗贴底，对话框居中。 */
internal enum class OverlayPlacement { Bottom, Center }

/**
 * 底部弹窗形态的浮层，**跑在页面自己的 window 里**。
 *
 * 和 M3 的差别，逐条写清楚，免得以后有人以为漏了：
 * - **高度**：内容撑开，最多到可用高度的 [maxHeightFraction]。M3 的「半展开 / 全展开」是
 *   `SheetState` 的两个锚点算出来的，而锚点在 `ModalBottomSheet` 内部更新（`updateAnchors`
 *   是 internal）—— 搬到 window 外面就拿不到锚点了，所以这里只保留「内容高度 + 上限」。
 * - **`sheetState`**：不参与。传进来的 `SheetState` 只有在 `ModalBottomSheet` 组合着的时候
 *   才有锚点，没有锚点时 `hide()` 是未定义行为。所以走这里时关闭必须通过 `onDismissRequest`，
 *   不能 `sheetState.hide()`。这是 `GlassSheet.kt` 里那个开关默认关掉的原因。
 * - **`properties`**：`ModalBottomSheetProperties` 的字段是 window 级设置
 *   （securePolicy / isFocusable …），同窗口浮层没有 window 可设，这里不读。
 */
@Composable
fun OverlayBottomSheet(
    host: OverlayHostState,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.extraLarge,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = contentColorFor(containerColor),
    tonalElevation: Dp = 0.dp,
    dragHandle: @Composable (() -> Unit)? = null,
    sheetGesturesEnabled: Boolean = true,
    maxHeightFraction: Float = 0.92f,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 策略在这里读：`backdropAvailable = true` 是这一步改动的全部要点。
    // 同一个 PANEL 目标，在独立 window 里只能 TINT，在同一个 window 里可以 BACKDROP。
    val policy = rememberGlassPolicy(backdropAvailable = true)
    val backdrop = LocalLiquidGlassBackdrop.current
    val dismiss by rememberUpdatedState(onDismissRequest)

    OverlaySlotContent(host) {
        OverlayLayer(
            placement = OverlayPlacement.Bottom,
            dragToDismiss = sheetGesturesEnabled,
            onDismissRequest = { dismiss() },
            modifier = modifier,
            policy = policy,
            shape = shape,
            containerColor = containerColor,
            contentColor = contentColor,
            tonalElevation = tonalElevation,
            backdrop = backdrop,
            panelMaxWidth = Dp.Infinity,
            maxHeightFraction = maxHeightFraction,
            dragHandle = dragHandle,
            content = content,
        )
    }
}

/**
 * 对话框形态的浮层，同样跑在页面自己的 window 里。
 *
 * 宽度仍然按 M3 的习惯限在 280..560，内容居中。
 * 没有拖拽、没有半展开：点 scrim、返回键、`onDismissRequest` 三条路都走同一个回调。
 */
@Composable
fun OverlayDialog(
    host: OverlayHostState,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.extraLarge,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = contentColorFor(containerColor),
    contentPadding: Dp = 24.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val policy = rememberGlassPolicy(backdropAvailable = true)
    val backdrop = LocalLiquidGlassBackdrop.current
    val dismiss by rememberUpdatedState(onDismissRequest)

    OverlaySlotContent(host) {
        OverlayLayer(
            placement = OverlayPlacement.Center,
            dragToDismiss = false,
            onDismissRequest = { dismiss() },
            modifier = modifier,
            policy = policy,
            shape = shape,
            containerColor = containerColor,
            contentColor = contentColor,
            tonalElevation = 0.dp,
            backdrop = backdrop,
            panelMinWidth = 280.dp,
            panelMaxWidth = 560.dp,
            maxHeightFraction = 0.9f,
            contentPadding = contentPadding,
            dragHandle = null,
            scrollable = true,
            content = content,
        )
    }
}

/**
 * scrim + 面板 + 拖拽 + 返回键，一次画完。
 *
 * 三件事必须同时成立才算「挡住下面」：
 * 1. scrim 铺满（`fillMaxSize`），整块区域才进命中测试；
 * 2. scrim 上有 `pointerInput` —— 光铺一层背景（`background` / `drawBehind`）的节点不报命中，
 *    点击会**穿过去**打到页面；
 * 3. 面板自己也有一个吞点击的 `pointerInput`，否则点面板上的空白会落到 scrim 上 → 直接关掉。
 */
@Composable
private fun OverlayLayer(
    placement: OverlayPlacement,
    dragToDismiss: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier,
    policy: GlassPolicy,
    shape: Shape,
    containerColor: Color,
    contentColor: Color,
    tonalElevation: Dp,
    backdrop: LayerBackdrop?,
    panelMaxWidth: Dp,
    panelMinWidth: Dp = 0.dp,
    maxHeightFraction: Float,
    contentPadding: Dp = 0.dp,
    dragHandle: @Composable (() -> Unit)?,
    /** 内容放进自己的滚动容器。对话框开，底部弹窗关（那里的内容用 `weight(1f)`） */
    scrollable: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 进场：位置由下面 `offset` 里的 `(1f - progress) * panelHeight` 决定（从下往上滑），
    // 这里的 progress 只管淡入和退场。两者都读在 layout/draw 阶段，不改 composition。
    var progressTarget by remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) { progressTarget = 1f }
    val progress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = tween(
            durationMillis = if (progressTarget == 0f) OVERLAY_EXIT_MS else OVERLAY_ENTER_MS,
        ),
        label = "overlayProgress",
    )

    // 拖拽位移（px，向下为正）。0 = 停到位，= 面板高度时整块拖出屏幕
    var dragOffset by remember { mutableStateOf(0f) }
    // 面板实测高度：关不关由它算比例
    var panelHeight by remember { mutableStateOf(0f) }
    var dragVelocity by remember { mutableStateOf(0f) }
    var lastDragTime by remember { mutableStateOf(0L) }
    // 双击 scrim / 拖到底又点一下：不让同一个浮层回调两次
    var dismissing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // 先把动画演完再回调：调用方在回调里把布尔量关掉，那一瞬间浮层整体消失，
    // 但动画已经演完了，所以没有「啪」一下的硬切
    fun dismissAnimated() {
        if (dismissing) return
        dismissing = true
        if (dragToDismiss && panelHeight > 0f) {
            scope.launch {
                animate(
                    initialValue = dragOffset,
                    targetValue = panelHeight,
                    animationSpec = tween(durationMillis = OVERLAY_EXIT_MS),
                ) { value, _ -> dragOffset = value }
                onDismissRequest()
                dismissing = false
            }
        } else {
            progressTarget = 0f
            scope.launch {
                delay(OVERLAY_EXIT_MS.toLong())
                onDismissRequest()
                dismissing = false
            }
        }
    }

    fun settleAfterDrag() {
        val height = panelHeight.coerceAtLeast(1f)
        val passed = dragOffset > height * OVERLAY_DISMISS_FRACTION
        val flung = dragVelocity > OVERLAY_DISMISS_VELOCITY
        if (passed || flung) {
            dismissAnimated()
        } else {
            scope.launch {
                animate(
                    initialValue = dragOffset,
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) { value, _ -> dragOffset = value }
            }
        }
    }

    // 返回键：`BackHandler` 按组合顺序注册，靠后的先拿到，而宿主正是按登记顺序画的，
    // 所以这里天然就是「只有最上层响应」
    BackHandler(enabled = true) { dismissAnimated() }

    // 高度上限只从**稳定**的屏幕尺寸算：不带 IME、不带 navigationBars。
    // 之前这里取的是「已经让开键盘」的 `BoxWithConstraints.maxHeight`，而面板高度 = 内容高度，
    // 键盘动画每推进一帧上限就变一次、面板就重新量一次 —— 「往里面打字时屏幕在抖」。
    Box(modifier = Modifier.fillMaxSize()) {
        // ── scrim ──
        // 跟着拖拽淡出：手指把面板往下推的时候，底下页面同时亮起来。
        // alpha 在 draw 阶段算：面板量到新高度时只让这一层重画，不重组整棵树
        // （开着玻璃时重组等于每帧重录一次快照，观感就是屏幕在抖）。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val dragProgress = if (panelHeight > 0f) {
                        (dragOffset / panelHeight).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    drawRect(
                        Color.Black.copy(alpha = OVERLAY_SCRIM_ALPHA * progress * (1f - dragProgress)),
                    )
                }
                .pointerInput(dragToDismiss) {
                    detectTapGestures(onTap = { dismissAnimated() })
                }
        )

        // ── 面板 ──
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // 固定上限：`maxHeight` 来自不带 insets 的根节点，键盘弹出来时它不变
            val panelMaxHeight = maxHeight * maxHeightFraction
            // 进场第一帧还没量到面板高度，用整屏高度兜底：从屏幕外面滑进来，而不是原地出现
            val slideFallbackPx = with(LocalDensity.current) { maxHeight.toPx() }
            // 只有上面的两个角是圆的。调用方传进来的可能是四角圆角（`extraLarge`），
            // 对贴底的弹窗来说下面两个角永远在屏幕外，画出来就是两条不该有的弧线
            val panelShape = when (placement) {
                OverlayPlacement.Bottom -> when (shape) {
                    is RoundedCornerShape -> RoundedCornerShape(
                        topStart = shape.topStart,
                        topEnd = shape.topEnd,
                        bottomEnd = CornerSize(0.dp),
                        bottomStart = CornerSize(0.dp),
                    )

                    else -> shape
                }

                OverlayPlacement.Center -> shape
            }
            // 底色：没有真快照时（浮层挂在组合根，LayerBackdrop 是 null）不能把 Surface
            // 交给透明 —— 半透明色层下面是别的页面的正文，条目之间会透字。这时用 0.97 实色，
            // 玻璃只留边和反光。有快照时保持原样（真折射，色层由快照负责）
            val glassOn = policy.isActiveFor(GlassTarget.PANEL)
            val refracts = glassOn &&
                policy.paintFor(GlassTarget.PANEL) == GlassPaint.BACKDROP &&
                backdrop != null
            val panelBackdrop = if (glassOn && !refracts) {
                containerColor.copy(alpha = PANEL_BACKDROP_ALPHA)
            } else {
                containerColor
            }
            // 位置用的 insets 按形态分开：
            //   Bottom — 面板**贴到窗口底边**（和 M3 底部弹窗一样）。navigationBars 不再把
            //     面板往上顶：一顶起来它的下边缘就悬在屏幕上，底部圆角也跟着露出来。手势条
            //     那一带改成“面板内部的下内边距”，见下面 Column。
            //   Center — 对话框居中于“键盘和手势条都不占”的那块区域，所以仍是并集。
            val panelInsets = when (placement) {
                OverlayPlacement.Bottom -> WindowInsets.ime
                OverlayPlacement.Center -> WindowInsets.ime.union(WindowInsets.navigationBars)
            }
            // 手势条那一带由面板**内部**补内边距（见下面 Column），所以在面板位置这一层
            // 只消费键盘 inset；navigationBars 故意留着不消费 —— 内层要按 layout-фаза 读它，
            // 而在组合阶段读（`asPaddingValues`）会在键盘每推进一帧时重组，那就是抖的来源
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // insets 只在这里读一次，而且是 layout-фаза：键盘动画不触发重组。
                    // 面板在「让开键盘之后」的区域里贴底（BottomCenter）/居中（Center）
                    .windowInsetsPadding(panelInsets)
                    // 面板把这几个 inset 吃掉：调用点里已经写好的 `.imePadding()` 再读会拿到 0。
                    // 之前没人 consume，面板和内容各改一次高度 —— 这是抖的第二个来源
                    .consumeWindowInsets(
                        if (placement == OverlayPlacement.Bottom) WindowInsets.ime else panelInsets,
                    ),
            ) {
                val horizontal = when (placement) {
                    OverlayPlacement.Bottom -> Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)

                    OverlayPlacement.Center -> Modifier
                        .widthIn(min = panelMinWidth, max = panelMaxWidth)
                        .align(Alignment.Center)
                }
                Surface(
                    modifier = modifier
                        .then(horizontal)
                        // 固定上限 + wrap 高度：内容短就贴底变矮，内容长就顶到上限；
                        // 上限不随键盘变化，所以量出来的高度也不会跟着键盘重算
                        .heightIn(max = panelMaxHeight)
                        // 进场：从下面滑上来，位移等于面板自己的高度，不是原地淡入
                        .offset {
                            val slidePx = if (panelHeight > 0f) panelHeight else slideFallbackPx
                            IntOffset(
                                x = 0,
                                y = (dragOffset + (1f - progress) * slidePx).roundToInt(),
                            )
                        }
                        .onSizeChanged { panelHeight = it.height.toFloat() }
                        .graphicsLayer { alpha = progress }
                        // 吞掉面板上的空白点击，否则会落到 scrim 上把浮层关掉
                        .pointerInput(Unit) { detectTapGestures { } }
                        .then(
                            if (dragToDismiss) {
                                Modifier.pointerInput(dragToDismiss) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            dragVelocity = 0f
                                            lastDragTime = 0L
                                        },
                                        onDragEnd = { settleAfterDrag() },
                                        onDragCancel = { settleAfterDrag() },
                                    ) { change, dragAmount ->
                                        change.consume()
                                        if (lastDragTime != 0L) {
                                            val dt = (change.uptimeMillis - lastDragTime).coerceAtLeast(1L)
                                            dragVelocity = dragAmount / dt.toFloat() * 1000f
                                        }
                                        lastDragTime = change.uptimeMillis
                                        dragOffset = (dragOffset + dragAmount).coerceAtLeast(0f)
                                    }
                                }
                            } else {
                                Modifier
                            }
                        )
                        .then(
                            if (glassOn) {
                                Modifier.glassSurfaceFor(
                                    target = GlassTarget.PANEL,
                                    shape = panelShape,
                                    policy = policy,
                                    backdrop = backdrop,
                                    containerColor = panelBackdrop,
                                    // 密度已经由底色的 0.97 承担，玻璃的 tint 关掉：
                                    // 它只画边、反光和内阴影
                                    tintAlphaScale = if (refracts) 1f else 0f,
                                )
                            } else {
                                Modifier
                            }
                        ),
                    shape = panelShape,
                    color = if (glassOn && !refracts) {
                        panelBackdrop
                    } else {
                        policy.containerColorFor(GlassTarget.PANEL, containerColor)
                    },
                    contentColor = contentColor,
                    // 玻璃自己带内外阴影；没开玻璃时补一层外投影，观感对上 M3 的弹窗
                    tonalElevation = if (glassOn) 0.dp else tonalElevation,
                    shadowElevation = if (glassOn) 0.dp else 8.dp,
                ) {
                    val scrollState = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(contentPadding)
                            // 贴底的面板把手势条这一带放在内部：面板本身到屏幕底边，内容不钻进去。
                            // inset 在 layout-фаза 读（`windowInsetsPadding`），不触发重组
                            .then(
                                if (placement == OverlayPlacement.Bottom) {
                                    Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                                } else {
                                    Modifier
                                }
                            )
                            // 对话框内容可能比上限高：给它自己的滚动，而不是被 Surface 裁掉。
                            // 底部弹窗不加：调用点的内容里有 `weight(1f)`，放进滚动容器会量成 0
                            .then(if (scrollable) Modifier.verticalScroll(scrollState) else Modifier),
                        horizontalAlignment = Alignment.Start,
                    ) {
                        // M3 的拖拽条自己居中、内容左对齐，两者不在同一个对齐方式上
                        if (dragHandle != null) {
                            Box(modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                dragHandle()
                            }
                        }
                        content()
                    }
                }
            }
        }
    }
}
