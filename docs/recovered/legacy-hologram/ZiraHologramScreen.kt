package com.nexoron.zira.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexoron.zira.R
import kotlin.math.sin

private val DeepSpace = Color(0xFF020916)
private val HoloBlue = Color(0xFF55C8FF)
private val SoftBlue = Color(0xFFB9E9FF)
private val Gold = Color(0xFFFFC96B)

/**
 * Zira's approved ship-computer hologram interface.
 * The supplied avatar art is the fixed visual reference. Animations are deliberately
 * restrained so the projection feels alive without changing her identity.
 */
@Composable
fun ZiraHologramScreen(
    onVoiceTap: () -> Unit = {},
    onAction: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val motion = rememberInfiniteTransition(label = "ziraMotion")
    val breathing by motion.animateFloat(
        initialValue = 0.985f, targetValue = 1.012f,
        animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathing"
    )
    val sway by motion.animateFloat(
        initialValue = -0.65f, targetValue = 0.65f,
        animationSpec = infiniteRepeatable(tween(5200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "sway"
    )
    val floatY by motion.animateFloat(
        initialValue = 2f, targetValue = -5f,
        animationSpec = infiniteRepeatable(tween(3400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "float"
    )
    val shimmer by motion.animateFloat(
        initialValue = 0.18f, targetValue = 0.42f,
        animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse),
        label = "shimmer"
    )

    Box(
        modifier = modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF06182D), DeepSpace, Color(0xFF01040B)))
        )
    ) {
        // Atmospheric ship-bay lighting and restrained moving hologram particles.
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.70f
            drawCircle(HoloBlue.copy(alpha = 0.07f), size.minDimension * 0.43f, center = androidx.compose.ui.geometry.Offset(cx, cy))
            for (i in 0..34) {
                val x = size.width * ((i * 37 % 97) / 97f)
                val y = size.height * ((i * 61 % 89) / 89f)
                val pulse = 0.25f + 0.25f * (0.5f + 0.5f * sin(i.toFloat() + shimmer * 8f))
                drawCircle(HoloBlue.copy(alpha = pulse), if (i % 5 == 0) 2.2f else 1.1f, androidx.compose.ui.geometry.Offset(x, y))
            }
            // Projection rings.
            drawOval(
                color = HoloBlue.copy(alpha = 0.48f),
                topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.19f, size.height * 0.79f),
                size = androidx.compose.ui.geometry.Size(size.width * 0.62f, size.height * 0.075f),
                style = Stroke(width = 2.dp.toPx())
            )
            drawOval(
                color = SoftBlue.copy(alpha = 0.18f),
                topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.25f, size.height * 0.795f),
                size = androidx.compose.ui.geometry.Size(size.width * 0.50f, size.height * 0.055f),
                style = Stroke(width = 1.dp.toPx())
            )
        }

        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("NEXORON", color = SoftBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                    Text("Z I R A", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Light, letterSpacing = 5.sp)
                    Text("SHIPBOARD AI  /  CORE ONLINE", color = HoloBlue, fontSize = 8.sp, letterSpacing = 1.5.sp)
                }
                Text("SYSTEMS  ●  ONLINE", color = HoloBlue, fontSize = 9.sp, letterSpacing = 1.sp)
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                // Avatar uses a single fixed art asset; only subtle projection motion is applied.
                Image(
                    painter = painterResource(R.drawable.zira_hologram),
                    contentDescription = "Zira, full-body blue holographic AI",
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxHeight(0.91f)
                        .widthIn(max = 360.dp)
                        .offset(y = floatY.dp)
                        .scale(scaleX = breathing, scaleY = breathing)
                        .rotate(sway)
                        .alpha(0.92f)
                )
                // Scanline wash.
                Canvas(Modifier.fillMaxSize().alpha(0.22f)) {
                    var y = 0f
                    while (y < size.height) {
                        drawLine(HoloBlue, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 0.6f)
                        y += 5.dp.toPx()
                    }
                }
                Column(
                    Modifier.align(Alignment.CenterStart).padding(top = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    listOf("COMMAND", "PROJECTS", "PRODUCTS", "RESEARCH").forEachIndexed { index, label ->
                        HoloPanel(label, selected = index == 0)
                    }
                }
                Column(
                    Modifier.align(Alignment.CenterEnd).widthIn(max = 142.dp).padding(top = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HoloPanel("ZIRA")
                    Text("I'm online. What shall we work on?", color = SoftBlue, fontSize = 11.sp, lineHeight = 15.sp)
                    listOf("New concept", "Market scan", "Design review", "Run tests").forEach { action ->
                        HoloAction(action) { onAction(action) }
                    }
                }
            }

            Surface(
                color = Color(0xCC061A30),
                shape = RoundedCornerShape(18.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, HoloBlue.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("◉", color = Gold, fontSize = 22.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("VOICE LINK", color = HoloBlue, fontSize = 9.sp, letterSpacing = 2.sp)
                        Text("Tap to speak with Zira", color = Color.White, fontSize = 13.sp)
                    }
                    androidx.compose.material3.TextButton(onClick = onVoiceTap) {
                        Text("SPEAK", color = SoftBlue, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun HoloPanel(label: String, selected: Boolean = false) {
    Surface(
        color = if (selected) Color(0x553A9ED6) else Color(0x99051629),
        shape = RoundedCornerShape(topStart = 4.dp, bottomEnd = 4.dp, topEnd = 12.dp, bottomStart = 12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) Gold else HoloBlue.copy(alpha = 0.6f))
    ) {
        Text(label, color = if (selected) Color.White else SoftBlue, fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp))
    }
}

@Composable
private fun HoloAction(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = Color(0xB3051A30),
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, HoloBlue.copy(alpha = 0.55f))
    ) {
        Text(label, color = Color.White, fontSize = 9.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp))
    }
}
