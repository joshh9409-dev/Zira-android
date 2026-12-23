package com.nexoron.zira.ui

import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Behaviour states for Zira's holographic presentation layer. */
enum class ZiraMode { IDLE, LISTENING, THINKING, SPEAKING, ATTENDING_PANEL }

enum class ZiraFocus { USER, LEFT_PANEL, RIGHT_PANEL }

data class ZiraMotion(
    val offset: IntOffset,
    val scale: Float,
    val tiltDegrees: Float,
    val glow: Float
)

/**
 * Drives restrained presentation motion while preserving the same avatar artwork.
 * Replace this image-layer motion with skeletal/3D animation once a rigged model exists.
 */
@Composable
fun rememberZiraMotion(mode: ZiraMode, focus: ZiraFocus): ZiraMotion {
    val infinite = rememberInfiniteTransition(label = "zira_motion_controller")

    val idleBreath by infinite.animateFloat(
        0.985f, 1.015f,
        infiniteRepeatable(tween(2800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "idle_breath"
    )
    val idleSway by infinite.animateFloat(
        -0.45f, 0.45f,
        infiniteRepeatable(tween(4600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "idle_sway"
    )
    val listeningPulse by infinite.animateFloat(
        0.98f, 1.025f,
        infiniteRepeatable(tween(850, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "listening_pulse"
    )
    val thinkingDrift by infinite.animateFloat(
        -4f, 4f,
        infiniteRepeatable(tween(1900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "thinking_drift"
    )
    val speakingPulse by infinite.animateFloat(
        0.99f, 1.012f,
        infiniteRepeatable(tween(360, easing = LinearEasing), RepeatMode.Reverse),
        label = "speaking_pulse"
    )
    val glowPulse by infinite.animateFloat(
        0.25f, 0.65f,
        infiniteRepeatable(tween(1200), RepeatMode.Reverse),
        label = "glow_pulse"
    )

    val targetX = when (focus) {
        ZiraFocus.USER -> 0
        ZiraFocus.LEFT_PANEL -> -24
        ZiraFocus.RIGHT_PANEL -> 24
    }
    val animatedX by animateIntAsState(targetX, tween(650, easing = FastOutSlowInEasing), label = "focus_x")

    return when (mode) {
        ZiraMode.IDLE -> ZiraMotion(IntOffset(animatedX, 0), idleBreath, idleSway, glowPulse)
        ZiraMode.LISTENING -> ZiraMotion(IntOffset(animatedX, -2), listeningPulse, 0f, 0.85f)
        ZiraMode.THINKING -> ZiraMotion(IntOffset(animatedX, thinkingDrift.roundToInt()), 0.995f, -0.25f, 0.55f)
        ZiraMode.SPEAKING -> ZiraMotion(IntOffset(animatedX, 0), speakingPulse, 0.2f, 0.95f)
        ZiraMode.ATTENDING_PANEL -> ZiraMotion(IntOffset(animatedX, -3), 1.0f, if (focus == ZiraFocus.LEFT_PANEL) -0.5f else 0.5f, 0.75f)
    }
}
