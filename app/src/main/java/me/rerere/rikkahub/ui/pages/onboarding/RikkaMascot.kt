package me.rerere.rikkahub.ui.pages.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import me.rerere.rikkahub.ui.theme.rememberMotionEnabled

/** Поза маскота. Каждая соответствует шагу мастера — Рикка кивает, думает или показывает. */
enum class MascotState {
    /** Дыхание, редкое моргание */
    Idle,
    /** Глаза закрыты (принудительно; в [Idle] моргание идёт само) */
    Blink,
    /** Улыбка и лёгкий подскок — «Готово» */
    Happy,
    /** Три точки над головой — «Проверяю» */
    Thinking,
    /** Наклон в сторону текущего шага */
    Pointing,
}

private const val BLINK_MIN_MS = 4_000L
private const val BLINK_MAX_MS = 7_000L
private const val BLINK_HOLD_MS = 110L
private val TWO_PI = (2 * PI).toFloat()

/**
 * Маскот «Рикка» — векторно, только фигуры в [Canvas]. Ни одного PNG: маскот обязан
 * читаться в любой теме, поэтому всё берётся из [MaterialTheme.colorScheme].
 *
 * Анимации: дыхание и моргание — самодельные циклы, они подчиняются
 * [rememberMotionEnabled] (при `motionScale = 0` замирают в статичной позе), а наклон/подскок
 * идут через [MaterialTheme.motionScheme] и сами схлопываются в `snap` при нулевой скорости.
 */
@Composable
fun RikkaMascot(
    state: MascotState,
    modifier: Modifier = Modifier,
) {
    val motionEnabled = rememberMotionEnabled()
    val colors = MaterialTheme.colorScheme
    val scheme = MaterialTheme.motionScheme

    // Моргание: раз в 4–7 секунд, само по себе. При выключенной анимации не тикает вовсе.
    var blinking by remember { mutableStateOf(false) }
    LaunchedEffect(motionEnabled) {
        blinking = false
        if (!motionEnabled) return@LaunchedEffect
        while (true) {
            delay(Random.nextLong(BLINK_MIN_MS, BLINK_MAX_MS))
            blinking = true
            delay(BLINK_HOLD_MS)
            blinking = false
        }
    }

    // Дыхание 0..1 (туда-обратно). Без анимации фиксируем середину — поза та же, кадров нет.
    val breath = if (motionEnabled) {
        val transition = rememberInfiniteTransition(label = "rikka_breath")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "rikka_breath_phase",
        )
        phase
    } else {
        0.5f
    }

    // Точки «думаю» — бегут по кругу, только когда есть движение
    val thinkingPhase = if (motionEnabled && state == MascotState.Thinking) {
        val transition = rememberInfiniteTransition(label = "rikka_thinking")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1300, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "rikka_thinking_phase",
        )
        phase
    } else {
        0.5f
    }

    // Подскок на «Готово»: мягкий, повторяется пока шаг на экране
    val hop = remember { Animatable(0f) }
    LaunchedEffect(state, motionEnabled) {
        if (!motionEnabled || state != MascotState.Happy) {
            hop.snapTo(0f)
            return@LaunchedEffect
        }
        while (true) {
            hop.animateTo(1f, tween(durationMillis = 240, easing = FastOutSlowInEasing))
            hop.animateTo(0f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
            delay(520)
        }
    }

    // Наклон в сторону шага — единственная «осмысленная» поза, поэтому идёт через motionScheme
    val tilt by animateFloatAsState(
        targetValue = if (state == MascotState.Pointing) 9f else 0f,
        animationSpec = scheme.defaultSpatialSpec(),
        label = "rikka_tilt",
    )

    val headFill = colors.primaryContainer
    val headLine = colors.primary
    val ink = colors.onPrimaryContainer
    val blushColor = colors.tertiary
    val accent = colors.secondary

    Canvas(modifier = modifier.rotate(tilt)) {
        val side = size.minDimension
        if (side <= 0f) return@Canvas

        val centerX = size.width / 2f
        // Мягкое сжатие-растяжение: 0.5 — нейтраль, поэтому вычитаем середину
        val breathe = 1f + (breath - 0.5f) * 0.035f
        val lift = hop.value * side * 0.055f
        val centerY = size.height * 0.52f - lift
        val radius = side * 0.30f

        // Тень на «полу» — по ней видно подскок
        drawOval(
            color = colors.onSurface.copy(alpha = 0.07f - 0.03f * hop.value),
            topLeft = Offset(centerX - radius * 0.78f, centerY + radius * 0.92f),
            size = Size(radius * 1.56f, radius * 0.20f),
        )

        // Уши: два круга за головой, поэтому рисуются первыми
        val earOffset = radius * 0.72f
        val earRadius = radius * 0.34f
        listOf(centerX - earOffset, centerX + earOffset).forEach { earX ->
            drawCircle(color = headFill, radius = earRadius, center = Offset(earX, centerY - radius * 0.74f))
            drawCircle(
                color = headLine.copy(alpha = 0.45f),
                radius = earRadius,
                center = Offset(earX, centerY - radius * 0.74f),
                style = Stroke(width = radius * 0.045f),
            )
            drawCircle(
                color = blushColor.copy(alpha = 0.55f),
                radius = earRadius * 0.48f,
                center = Offset(earX, centerY - radius * 0.72f),
            )
        }

        // Голова
        val headTop = centerY - radius * breathe
        val headRect = Rect(
            offset = Offset(centerX - radius, headTop),
            size = Size(radius * 2f, radius * 2f * breathe),
        )
        drawOval(color = headFill, topLeft = headRect.topLeft, size = headRect.size)

        // Чёлка: косой срез внутри головы, обрезанный по её контуру
        val fringe = Path().apply {
            moveTo(headRect.left, headTop)
            lineTo(headRect.right, headTop)
            lineTo(headRect.right, centerY - radius * 0.24f)
            cubicTo(
                centerX + radius * 0.35f, centerY + radius * 0.26f,
                centerX - radius * 0.55f, centerY + radius * 0.10f,
                headRect.left, centerY - radius * 0.12f,
            )
            close()
        }
        clipPath(Path().apply { addOval(headRect) }) {
            drawPath(path = fringe, color = headLine)
        }

        // Контур головы поверх чёлки
        drawOval(
            color = headLine.copy(alpha = 0.5f),
            topLeft = headRect.topLeft,
            size = headRect.size,
            style = Stroke(width = radius * 0.04f),
        )

        // Щёки
        listOf(centerX - radius * 0.56f, centerX + radius * 0.56f).forEach { cheekX ->
            drawOval(
                color = blushColor.copy(alpha = 0.42f),
                topLeft = Offset(cheekX - radius * 0.13f, centerY + radius * 0.06f),
                size = Size(radius * 0.26f, radius * 0.16f),
            )
        }

        // Глаза
        val eyeGap = radius * 0.40f
        val eyeCenterY = centerY - radius * 0.02f
        val eyeHalfWidth = radius * 0.085f
        val eyeHeight = radius * 0.20f
        val eyesClosed = blinking || state == MascotState.Blink
        val happyEyes = state == MascotState.Happy

        listOf(centerX - eyeGap, centerX + eyeGap).forEach { eyeX ->
            when {
                happyEyes -> drawArc(
                    color = ink,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(eyeX - radius * 0.13f, eyeCenterY - radius * 0.03f),
                    size = Size(radius * 0.26f, radius * 0.16f),
                    style = Stroke(width = radius * 0.07f, cap = StrokeCap.Round),
                )

                eyesClosed -> drawLine(
                    color = ink,
                    start = Offset(eyeX - eyeHalfWidth, eyeCenterY),
                    end = Offset(eyeX + eyeHalfWidth, eyeCenterY),
                    strokeWidth = radius * 0.07f,
                    cap = StrokeCap.Round,
                )

                else -> {
                    drawOval(
                        color = ink,
                        topLeft = Offset(eyeX - eyeHalfWidth, eyeCenterY - eyeHeight / 2f),
                        size = Size(eyeHalfWidth * 2f, eyeHeight),
                    )
                    // Блик цветом головы: читается и в светлой, и в тёмной теме
                    drawCircle(
                        color = headFill.copy(alpha = 0.9f),
                        radius = eyeHalfWidth * 0.42f,
                        center = Offset(eyeX + eyeHalfWidth * 0.28f, eyeCenterY - eyeHeight * 0.26f),
                    )
                }
            }
        }

        // Рот
        val mouthCenterY = centerY + radius * 0.34f
        if (state == MascotState.Thinking) {
            drawLine(
                color = ink.copy(alpha = 0.85f),
                start = Offset(centerX - radius * 0.14f, mouthCenterY),
                end = Offset(centerX + radius * 0.14f, mouthCenterY),
                strokeWidth = radius * 0.065f,
                cap = StrokeCap.Round,
            )
        } else {
            val mouthWidth = radius * if (state == MascotState.Happy) 0.62f else 0.46f
            val mouthHeight = radius * if (state == MascotState.Happy) 0.40f else 0.28f
            drawArc(
                color = ink,
                startAngle = 18f,
                sweepAngle = 144f,
                useCenter = false,
                topLeft = Offset(centerX - mouthWidth / 2f, mouthCenterY - mouthHeight * 0.35f),
                size = Size(mouthWidth, mouthHeight),
                style = Stroke(width = radius * 0.065f, cap = StrokeCap.Round),
            )
        }

        // Точки над головой — «думаю»
        if (state == MascotState.Thinking) {
            val dotsY = headTop - radius * 0.42f
            repeat(3) { index ->
                val offset = (thinkingPhase + index * 0.22f) % 1f
                val wave = 0.5f + 0.5f * sin(offset * TWO_PI - (PI.toFloat() / 2f))
                drawCircle(
                    color = accent.copy(alpha = 0.30f + 0.55f * wave),
                    radius = radius * (0.075f + 0.02f * wave),
                    center = Offset(
                        x = centerX + (index - 1) * radius * 0.36f,
                        y = dotsY - radius * 0.14f * wave,
                    ),
                )
            }
        }

        // Рука — «смотри сюда», работает вместе с наклоном
        if (state == MascotState.Pointing) {
            val handStart = Offset(centerX + radius * 0.82f, centerY + radius * 0.22f)
            val handEnd = Offset(centerX + radius * 1.58f, centerY - radius * 0.30f)
            drawLine(
                color = headLine,
                start = handStart,
                end = handEnd,
                strokeWidth = radius * 0.12f,
                cap = StrokeCap.Round,
            )
            drawCircle(color = headLine, radius = radius * 0.15f, center = handEnd)
        }
    }
}

/** Свечение под маскотом для «сцены» первого шага — без него фигура висит в пустоте. */
@Composable
internal fun MascotGlow(modifier: Modifier = Modifier) {
    val glow = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2f
        drawCircle(
            color = glow,
            radius = radius,
            center = Offset(size.width / 2f, size.height / 2f),
        )
    }
}
