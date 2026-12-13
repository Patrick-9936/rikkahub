package me.rerere.rikkahub.ui.theme

import androidx.compose.animation.core.SnapSpec
import androidx.compose.material3.MotionScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 动画倍率的真值表。
 *
 * 「动画 0% 还是动」的用户反馈有两个来源：要么倍率没进 `motionScheme`，要么
 * 自画的循环动画（shimmer/脉冲/旋转）压根不看这个值。前一半在这里钉死。
 */
class MotionScaleTest {

    @Test
    fun `zero scale is the snapshot bucket`() {
        assertEquals(MotionBucket.Snap, motionBucket(0f))
        assertEquals(MotionBucket.Snap, motionBucket(-1f))
        // 盘上被手改成 1e-9 也不能让动画悬在 16ms 上永远爬
        assertEquals(MotionBucket.Snap, motionBucket(1e-9f))
        assertEquals(MotionBucket.Snap, motionBucket(MOTION_OFF_THRESHOLD))
    }

    @Test
    fun `nan scale falls back to no motion instead of a random duration`() {
        assertEquals(MotionBucket.Snap, motionBucket(Float.NaN))
    }

    @Test
    fun `default scale keeps the theme timing untouched`() {
        assertEquals(MotionBucket.Native, motionBucket(1f))
        assertEquals(MotionBucket.Native, motionBucket(4f))
    }

    @Test
    fun `anything in between is scaled`() {
        assertEquals(MotionBucket.Scaled, motionBucket(0.5f))
        assertEquals(MotionBucket.Scaled, motionBucket(0.01f))
    }

    @Test
    fun `zero scale hands out snap specs, not just a short tween`() {
        // 真正的保证：0 倍速时主题拿到的 spec 是 snap()，不是 16ms 的 tween。
        // 16ms 的 tween 在屏幕上还是「动了一下」，缩放/淡入淡出全都看得见。
        val scheme = scaledMotionScheme(MotionScheme.expressive(), 0f)
        assertTrue(scheme.defaultSpatialSpec<Float>() is SnapSpec<*>)
        assertTrue(scheme.fastSpatialSpec<Float>() is SnapSpec<*>)
        assertTrue(scheme.slowSpatialSpec<Float>() is SnapSpec<*>)
        assertTrue(scheme.defaultEffectsSpec<Float>() is SnapSpec<*>)
        assertTrue(scheme.fastEffectsSpec<Float>() is SnapSpec<*>)
        assertTrue(scheme.slowEffectsSpec<Float>() is SnapSpec<*>)
    }

    @Test
    fun `full scale returns the very same scheme instance`() {
        // 1.0 必须原样返回，否则默认外观下的手感和升级前不一样
        val base = MotionScheme.expressive()
        assertTrue(scaledMotionScheme(base, 1f) === base)
    }
}
