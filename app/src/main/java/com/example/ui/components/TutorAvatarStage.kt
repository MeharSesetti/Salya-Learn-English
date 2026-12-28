package com.example.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.R
import com.example.data.model.TutorCharacter
import com.example.ui.theme.LocalTutorColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class TutorGesture(@StringRes val labelRes: Int) {
    IDLE(R.string.tutor_gesture_idle),
    WAVING(R.string.tutor_gesture_waving),
    LISTENING(R.string.tutor_gesture_listening),
    THINKING(R.string.tutor_gesture_thinking),
    SPEAKING(R.string.tutor_gesture_speaking),
    CELEBRATING(R.string.tutor_gesture_celebrating),
    COACHING(R.string.tutor_gesture_coaching),
}

@Composable
fun VirtualTutorCanvas(
    gesture: TutorGesture,
    rmsLevel: Float,
    modifier: Modifier = Modifier,
    character: TutorCharacter = TutorCharacter.FEMALE,
    accessibilityLabel: String = "Virtual AI tutor ${character.displayName}",
) {
    val tutorColors = LocalTutorColors.current
    val inf = rememberInfiniteTransition(label = "tutor_motion")

    val breath by inf.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breath",
    )
    val blinkCycle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart),
        label = "blink",
    )
    val wavePhase by inf.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "wave",
    )
    val speakPhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI.toFloat()),
        animationSpec = infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Restart),
        label = "speak",
    )
    val gesturePhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI.toFloat()),
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
        label = "gesture_cycle",
    )
    val sparklePhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "sparkle",
    )
    val orbitAngle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(12000, easing = LinearEasing), RepeatMode.Restart),
        label = "orbit",
    )

    val targetHeadTilt = when (gesture) {
        TutorGesture.LISTENING -> -6.5f
        TutorGesture.THINKING -> 7.5f
        TutorGesture.WAVING -> 4f * wavePhase
        TutorGesture.SPEAKING -> 3.6f * sin(gesturePhase)
        TutorGesture.CELEBRATING -> 5f * sin(gesturePhase * 2f)
        TutorGesture.COACHING -> -3.5f
        TutorGesture.IDLE -> 1.5f * breath
    }
    val headTilt by animateFloatAsState(
        targetValue = targetHeadTilt,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 200f),
        label = "headTilt",
    )

    val targetHeadNod = when (gesture) {
        TutorGesture.SPEAKING -> abs(sin(speakPhase)) * 0.012f
        TutorGesture.LISTENING -> 0.014f
        TutorGesture.CELEBRATING -> -abs(sin(gesturePhase * 2f)) * 0.022f
        TutorGesture.COACHING -> sin(gesturePhase) * 0.008f
        else -> breath * 0.008f
    }
    val headNod by animateFloatAsState(
        targetValue = targetHeadNod,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 220f),
        label = "headNod",
    )

    val isMale = character == TutorCharacter.MALE
    val defaultGlow = if (isMale) Color(0xFF5C8EF5) else Color(0xFF2CC8AF)
    val glowTargetColor = when (gesture) {
        TutorGesture.LISTENING -> Color(0xFFF59E56)
        TutorGesture.SPEAKING -> defaultGlow
        TutorGesture.THINKING -> Color(0xFF7FA7F5)
        TutorGesture.CELEBRATING -> Color(0xFF4ADE80)
        TutorGesture.COACHING -> Color(0xFFF59E56)
        TutorGesture.WAVING -> defaultGlow
        TutorGesture.IDLE -> defaultGlow
    }
    val glowColor by animateColorAsState(
        targetValue = glowTargetColor,
        animationSpec = tween(380),
        label = "glowColor",
    )

    val rmsBoost by animateFloatAsState(
        targetValue = if (gesture == TutorGesture.LISTENING) rmsLevel else 0f,
        animationSpec = tween(120),
        label = "rmsBoost",
    )

    val isBlinking = gesture != TutorGesture.CELEBRATING && blinkCycle > 0.94f

    // 3D studio-lit palettes matching the live web app
    val skinHighlight = if (isMale) Color(0xFFF7D1B0) else Color(0xFFFFE2C9)
    val skinMid = if (isMale) Color(0xFFE0AA83) else Color(0xFFF0BA95)
    val skinShadow = if (isMale) Color(0xFFB87C55) else Color(0xFFC88D68)
    val blushColor = Color(0xFFEA8E7A)

    val hairSheen = Color(0xFF574740)
    val hairBase = Color(0xFF261D1A)
    val hairDeep = Color(0xFF100C0B)

    val suitHighlight = if (isMale) Color(0xFF35527A) else Color(0xFF22A08D)
    val suitMid = if (isMale) Color(0xFF1E314D) else Color(0xFF0F6B5E)
    val suitDeep = if (isMale) Color(0xFF0E1826) else Color(0xFF063B34)

    val collarColor = Color(0xFFF4F7F6)
    val tieColor = Color(0xFF18917F)
    val irisColor = Color(0xFF2B1E1A)
    val pupilColor = Color(0xFF0D0908)
    val mouthInner = Color(0xFF6D2325)
    val tongueColor = Color(0xFFD96B6B)
    val accentGold = Color(0xFFF4A261)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .semantics { contentDescription = accessibilityLabel },
    ) {
        val s = min(size.width, size.height)
        val cx = size.width / 2f
        val cy = size.height / 2f + s * 0.06f

        // 1. Dark studio ambient vignette + holographic floor pedestal
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF111B21), Color(0xFF0A1115)),
            ),
            size = size,
        )

        val baseRadius = s * 0.39f
        val ringPulse = when (gesture) {
            TutorGesture.SPEAKING -> abs(sin(speakPhase)) * 0.06f
            TutorGesture.LISTENING -> 0.03f + rmsBoost * 0.10f
            TutorGesture.CELEBRATING -> abs(sin(gesturePhase * 2f)) * 0.05f
            else -> breath * 0.015f
        }

        // Key ambient studio glow behind character
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    glowColor.copy(alpha = 0.28f),
                    glowColor.copy(alpha = 0.10f),
                    Color.Transparent,
                ),
                center = Offset(cx, cy - s * 0.05f),
                radius = baseRadius * (1.55f + ringPulse),
            ),
            radius = baseRadius * (1.55f + ringPulse),
            center = Offset(cx, cy - s * 0.05f),
        )

        // Holographic glowing floor ellipse
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    glowColor.copy(alpha = 0.42f),
                    glowColor.copy(alpha = 0.12f),
                    Color.Transparent,
                ),
                center = Offset(cx, cy + s * 0.41f),
                radius = s * 0.36f,
            ),
            topLeft = Offset(cx - s * 0.36f, cy + s * 0.34f),
            size = Size(s * 0.72f, s * 0.14f),
        )

        // Rotating dashed orbital halo ring
        rotate(degrees = orbitAngle, pivot = Offset(cx, cy - s * 0.05f)) {
            drawCircle(
                color = glowColor.copy(alpha = 0.26f),
                radius = baseRadius * 1.12f,
                center = Offset(cx, cy - s * 0.05f),
                style = Stroke(
                    width = s * 0.007f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(s * 0.07f, s * 0.05f)),
                ),
            )
        }

        // Pulsing acoustic ring
        drawCircle(
            color = glowColor.copy(alpha = (0.34f + ringPulse * 2.2f).coerceAtMost(0.75f)),
            radius = baseRadius * (0.98f + ringPulse * 0.85f),
            center = Offset(cx, cy - s * 0.05f),
            style = Stroke(width = s * 0.011f),
        )

        // Inner soft glass halo
        drawCircle(
            color = glowColor.copy(alpha = 0.09f),
            radius = baseRadius * 0.88f,
            center = Offset(cx, cy - s * 0.05f),
        )

        if (gesture == TutorGesture.SPEAKING || gesture == TutorGesture.LISTENING) {
            drawSideAcousticBars(
                cx = cx,
                cy = cy - s * 0.06f,
                s = s,
                phase = if (gesture == TutorGesture.SPEAKING) speakPhase else gesturePhase * 2f,
                energy = if (gesture == TutorGesture.LISTENING) (0.38f + rmsBoost * 0.9f) else 0.92f,
                color = glowColor.copy(alpha = 0.85f),
            )
        }

        val bodyYShift = breath * s * 0.009f + headNod * s * 0.35f
        val headCenter = Offset(cx, cy - s * 0.10f + bodyYShift)

        // Reusable volumetric 3D brushes anchored to character geometry
        val skinBrush = Brush.radialGradient(
            colors = listOf(skinHighlight, skinMid, skinShadow),
            center = Offset(headCenter.x - s * 0.055f, headCenter.y - s * 0.075f),
            radius = s * 0.25f,
        )
        val hairBrush = Brush.radialGradient(
            colors = listOf(hairSheen, hairBase, hairDeep),
            center = Offset(headCenter.x - s * 0.06f, headCenter.y - s * 0.14f),
            radius = s * 0.28f,
        )
        val torsoTopY = cy + s * 0.115f + bodyYShift * 0.5f
        val suitBrush = Brush.linearGradient(
            colors = listOf(suitHighlight, suitMid, suitDeep),
            start = Offset(cx - s * 0.24f, torsoTopY),
            end = Offset(cx + s * 0.26f, cy + s * 0.44f),
        )
        val rimBrush = Brush.verticalGradient(
            colors = listOf(glowColor.copy(alpha = 0.88f), glowColor.copy(alpha = 0.0f)),
            startY = headCenter.y - s * 0.16f,
            endY = headCenter.y + s * 0.16f,
        )

        // 2. Back hair layer (female bob waves)
        if (!isMale) {
            withTransform({
                rotate(degrees = headTilt * 0.65f, pivot = Offset(cx, cy + s * 0.06f))
            }) {
                drawOval(
                    brush = hairBrush,
                    topLeft = Offset(headCenter.x - s * 0.19f, headCenter.y - s * 0.175f),
                    size = Size(s * 0.38f, s * 0.40f),
                )
            }
        }

        // 3. Sculpted 3D torso / tailored blazer
        val shoulderHalfW = if (isMale) s * 0.262f else s * 0.245f
        val torsoPath = Path().apply {
            moveTo(cx - shoulderHalfW, cy + s * 0.43f)
            cubicTo(
                cx - shoulderHalfW * 1.02f, torsoTopY + s * 0.09f,
                cx - s * 0.185f, torsoTopY + s * 0.01f,
                cx - s * 0.075f, torsoTopY,
            )
            lineTo(cx + s * 0.075f, torsoTopY)
            cubicTo(
                cx + s * 0.185f, torsoTopY + s * 0.01f,
                cx + shoulderHalfW * 1.02f, torsoTopY + s * 0.09f,
                cx + shoulderHalfW, cy + s * 0.43f,
            )
            close()
        }
        drawPath(torsoPath, brush = suitBrush)
        drawPath(torsoPath, color = Color.White.copy(alpha = 0.16f), style = Stroke(width = s * 0.007f))

        if (isMale) {
            val shirtV = Path().apply {
                moveTo(cx - s * 0.07f, torsoTopY)
                lineTo(cx + s * 0.07f, torsoTopY)
                lineTo(cx, torsoTopY + s * 0.22f)
                close()
            }
            drawPath(shirtV, color = collarColor)

            val tiePath = Path().apply {
                moveTo(cx - s * 0.018f, torsoTopY + s * 0.055f)
                lineTo(cx + s * 0.018f, torsoTopY + s * 0.055f)
                lineTo(cx + s * 0.025f, torsoTopY + s * 0.205f)
                lineTo(cx, torsoTopY + s * 0.225f)
                lineTo(cx - s * 0.025f, torsoTopY + s * 0.205f)
                close()
            }
            drawPath(tiePath, color = tieColor)
            drawRoundRect(
                color = Color(0xFF0A4F45),
                topLeft = Offset(cx - s * 0.020f, torsoTopY + s * 0.036f),
                size = Size(s * 0.040f, s * 0.026f),
                cornerRadius = CornerRadius(s * 0.01f),
            )

            val leftLapel = Path().apply {
                moveTo(cx - s * 0.07f, torsoTopY)
                lineTo(cx - s * 0.128f, torsoTopY + s * 0.075f)
                lineTo(cx, torsoTopY + s * 0.225f)
                close()
            }
            val rightLapel = Path().apply {
                moveTo(cx + s * 0.07f, torsoTopY)
                lineTo(cx + s * 0.128f, torsoTopY + s * 0.075f)
                lineTo(cx, torsoTopY + s * 0.225f)
                close()
            }
            drawPath(leftLapel, color = suitDeep)
            drawPath(rightLapel, color = suitDeep)

            drawLine(
                color = accentGold,
                start = Offset(cx + s * 0.105f, torsoTopY + s * 0.145f),
                end = Offset(cx + s * 0.155f, torsoTopY + s * 0.145f),
                strokeWidth = s * 0.014f,
                cap = StrokeCap.Round,
            )
        } else {
            val lapelPath = Path().apply {
                moveTo(cx - s * 0.068f, torsoTopY)
                quadraticTo(cx, torsoTopY + s * 0.128f, cx + s * 0.068f, torsoTopY)
                lineTo(cx + s * 0.098f, torsoTopY + s * 0.02f)
                quadraticTo(cx, torsoTopY + s * 0.168f, cx - s * 0.098f, torsoTopY + s * 0.02f)
                close()
            }
            drawPath(lapelPath, color = suitDeep)

            val collarPath = Path().apply {
                moveTo(cx - s * 0.068f, torsoTopY)
                quadraticTo(cx, torsoTopY + s * 0.118f, cx + s * 0.068f, torsoTopY)
                close()
            }
            drawPath(collarPath, color = collarColor)
        }

        // 4. Shaded 3D neck with ambient occlusion under chin
        val neckW = if (isMale) s * 0.108f else s * 0.096f
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF915C3C), skinShadow, skinMid),
                startY = headCenter.y + s * 0.09f,
                endY = headCenter.y + s * 0.22f,
            ),
            topLeft = Offset(cx - neckW / 2f, headCenter.y + s * 0.092f),
            size = Size(neckW, s * 0.132f),
            cornerRadius = CornerRadius(s * 0.04f),
        )

        // 5. Sculpted 3D Head & Expressive Facial Features
        withTransform({
            rotate(degrees = headTilt, pivot = Offset(cx, headCenter.y + s * 0.11f))
        }) {
            // Ears with subtle shading
            drawCircle(skinShadow, radius = s * 0.038f, center = Offset(headCenter.x - s * 0.148f, headCenter.y + s * 0.012f))
            drawCircle(skinShadow, radius = s * 0.038f, center = Offset(headCenter.x + s * 0.148f, headCenter.y + s * 0.012f))

            // Volumetric face shape with luminous rim-light stroke
            if (isMale) {
                drawRoundRect(
                    brush = skinBrush,
                    topLeft = Offset(headCenter.x - s * 0.148f, headCenter.y - s * 0.148f),
                    size = Size(s * 0.296f, s * 0.308f),
                    cornerRadius = CornerRadius(s * 0.125f, s * 0.125f),
                )
                drawRoundRect(
                    brush = rimBrush,
                    topLeft = Offset(headCenter.x - s * 0.148f, headCenter.y - s * 0.148f),
                    size = Size(s * 0.296f, s * 0.308f),
                    cornerRadius = CornerRadius(s * 0.125f, s * 0.125f),
                    style = Stroke(width = s * 0.008f),
                )
                drawArc(
                    color = hairBase.copy(alpha = 0.14f),
                    startAngle = 18f,
                    sweepAngle = 144f,
                    useCenter = false,
                    topLeft = Offset(headCenter.x - s * 0.126f, headCenter.y + s * 0.006f),
                    size = Size(s * 0.252f, s * 0.148f),
                    style = Stroke(width = s * 0.022f, cap = StrokeCap.Round),
                )
            } else {
                drawOval(
                    brush = skinBrush,
                    topLeft = Offset(headCenter.x - s * 0.148f, headCenter.y - s * 0.15f),
                    size = Size(s * 0.296f, s * 0.315f),
                )
                drawOval(
                    brush = rimBrush,
                    topLeft = Offset(headCenter.x - s * 0.148f, headCenter.y - s * 0.15f),
                    size = Size(s * 0.296f, s * 0.315f),
                    style = Stroke(width = s * 0.008f),
                )
            }

            // Soft forehead specular studio highlight
            drawOval(
                color = Color.White.copy(alpha = 0.20f),
                topLeft = Offset(headCenter.x - s * 0.088f, headCenter.y - s * 0.122f),
                size = Size(s * 0.115f, s * 0.044f),
            )

            // Soft rosy cheeks
            val cheekAlpha = when {
                gesture == TutorGesture.CELEBRATING && !isMale -> 0.40f
                isMale -> 0.15f
                else -> 0.28f
            }
            drawOval(
                color = blushColor.copy(alpha = cheekAlpha),
                topLeft = Offset(headCenter.x - s * 0.120f, headCenter.y + s * 0.032f),
                size = Size(s * 0.060f, s * 0.032f),
            )
            drawOval(
                color = blushColor.copy(alpha = cheekAlpha),
                topLeft = Offset(headCenter.x + s * 0.060f, headCenter.y + s * 0.032f),
                size = Size(s * 0.060f, s * 0.032f),
            )

            // Hair styling with glossy studio sheen
            if (isMale) {
                val maleHair = Path().apply {
                    moveTo(headCenter.x - s * 0.154f, headCenter.y - s * 0.025f)
                    cubicTo(
                        headCenter.x - s * 0.170f, headCenter.y - s * 0.168f,
                        headCenter.x - s * 0.055f, headCenter.y - s * 0.208f,
                        headCenter.x + s * 0.088f, headCenter.y - s * 0.188f,
                    )
                    cubicTo(
                        headCenter.x + s * 0.168f, headCenter.y - s * 0.170f,
                        headCenter.x + s * 0.174f, headCenter.y - s * 0.085f,
                        headCenter.x + s * 0.154f, headCenter.y - s * 0.020f,
                    )
                    lineTo(headCenter.x + s * 0.132f, headCenter.y - s * 0.048f)
                    cubicTo(
                        headCenter.x + s * 0.095f, headCenter.y - s * 0.115f,
                        headCenter.x - s * 0.025f, headCenter.y - s * 0.125f,
                        headCenter.x - s * 0.128f, headCenter.y - s * 0.070f,
                    )
                    lineTo(headCenter.x - s * 0.136f, headCenter.y - s * 0.020f)
                    close()
                }
                drawPath(maleHair, brush = hairBrush)
                drawArc(
                    color = Color.White.copy(alpha = 0.22f),
                    startAngle = 212f,
                    sweepAngle = 62f,
                    useCenter = false,
                    topLeft = Offset(headCenter.x - s * 0.11f, headCenter.y - s * 0.168f),
                    size = Size(s * 0.21f, s * 0.105f),
                    style = Stroke(width = s * 0.015f, cap = StrokeCap.Round),
                )
            } else {
                val crownPath = Path().apply {
                    moveTo(headCenter.x - s * 0.156f, headCenter.y - s * 0.02f)
                    cubicTo(
                        headCenter.x - s * 0.182f, headCenter.y - s * 0.182f,
                        headCenter.x + s * 0.03f, headCenter.y - s * 0.212f,
                        headCenter.x + s * 0.156f, headCenter.y - s * 0.105f,
                    )
                    cubicTo(
                        headCenter.x + s * 0.176f, headCenter.y - s * 0.045f,
                        headCenter.x + s * 0.156f, headCenter.y - s * 0.01f,
                        headCenter.x + s * 0.138f, headCenter.y - s * 0.025f,
                    )
                    cubicTo(
                        headCenter.x + s * 0.085f, headCenter.y - s * 0.105f,
                        headCenter.x - s * 0.045f, headCenter.y - s * 0.115f,
                        headCenter.x - s * 0.132f, headCenter.y - s * 0.035f,
                    )
                    close()
                }
                drawPath(crownPath, brush = hairBrush)
                drawArc(
                    color = Color.White.copy(alpha = 0.22f),
                    startAngle = 200f,
                    sweepAngle = 72f,
                    useCenter = false,
                    topLeft = Offset(headCenter.x - s * 0.115f, headCenter.y - s * 0.155f),
                    size = Size(s * 0.22f, s * 0.135f),
                    style = Stroke(width = s * 0.015f, cap = StrokeCap.Round),
                )
                rotate(degrees = -18f, pivot = Offset(headCenter.x + s * 0.105f, headCenter.y - s * 0.092f)) {
                    drawRoundRect(
                        color = accentGold,
                        topLeft = Offset(headCenter.x + s * 0.085f, headCenter.y - s * 0.102f),
                        size = Size(s * 0.045f, s * 0.018f),
                        cornerRadius = CornerRadius(s * 0.01f),
                    )
                }
            }

            // Sleek wireless AI tutor ear-mic with glowing LED indicator
            drawCircle(
                color = Color(0xFF101417),
                radius = s * 0.018f,
                center = Offset(headCenter.x - s * 0.148f, headCenter.y + s * 0.030f),
            )
            drawCircle(
                color = glowColor,
                radius = s * 0.018f,
                center = Offset(headCenter.x - s * 0.148f, headCenter.y + s * 0.030f),
                style = Stroke(width = s * 0.005f),
            )
            val micArm = Path().apply {
                moveTo(headCenter.x - s * 0.144f, headCenter.y + s * 0.035f)
                quadraticTo(
                    headCenter.x - s * 0.12f, headCenter.y + s * 0.088f,
                    headCenter.x - s * 0.068f, headCenter.y + s * 0.096f,
                )
            }
            drawPath(micArm, color = Color(0xFF1E252A), style = Stroke(width = s * 0.009f, cap = StrokeCap.Round))
            drawCircle(
                color = glowColor.copy(alpha = 0.38f),
                radius = s * 0.018f,
                center = Offset(headCenter.x - s * 0.064f, headCenter.y + s * 0.096f),
            )
            drawCircle(
                color = glowColor,
                radius = s * 0.009f,
                center = Offset(headCenter.x - s * 0.064f, headCenter.y + s * 0.096f),
            )

            // Glossy layered 3D eyes (sclera + iris + pupil + dual catchlights)
            val gazeX = when (gesture) {
                TutorGesture.THINKING -> s * 0.012f
                TutorGesture.SPEAKING -> sin(gesturePhase) * s * 0.005f
                else -> 0f
            }
            val gazeY = if (gesture == TutorGesture.THINKING) -s * 0.011f else 0f
            val leftEyePos = Offset(headCenter.x - s * 0.056f + gazeX, headCenter.y - s * 0.005f + gazeY)
            val rightEyePos = Offset(headCenter.x + s * 0.056f + gazeX, headCenter.y - s * 0.005f + gazeY)

            if (gesture == TutorGesture.CELEBRATING) {
                val eyeStroke = Stroke(width = s * 0.015f, cap = StrokeCap.Round)
                drawArc(irisColor, 200f, 140f, false, Offset(leftEyePos.x - s * 0.025f, leftEyePos.y - s * 0.015f), Size(s * 0.05f, s * 0.036f), style = eyeStroke)
                drawArc(irisColor, 200f, 140f, false, Offset(rightEyePos.x - s * 0.025f, rightEyePos.y - s * 0.015f), Size(s * 0.05f, s * 0.036f), style = eyeStroke)
            } else if (isBlinking) {
                val w = s * 0.013f
                drawLine(irisColor, Offset(leftEyePos.x - s * 0.022f, leftEyePos.y), Offset(leftEyePos.x + s * 0.022f, leftEyePos.y), strokeWidth = w, cap = StrokeCap.Round)
                drawLine(irisColor, Offset(rightEyePos.x - s * 0.022f, rightEyePos.y), Offset(rightEyePos.x + s * 0.022f, rightEyePos.y), strokeWidth = w, cap = StrokeCap.Round)
            } else {
                val scleraRx = s * 0.028f
                val scleraRy = if (gesture == TutorGesture.LISTENING) s * 0.032f else s * 0.029f
                val irisR = s * 0.0185f
                listOf(leftEyePos, rightEyePos).forEach { eye ->
                    drawOval(
                        color = Color.White,
                        topLeft = Offset(eye.x - scleraRx, eye.y - scleraRy),
                        size = Size(scleraRx * 2f, scleraRy * 2f),
                    )
                    drawCircle(irisColor, radius = irisR, center = eye)
                    drawCircle(pupilColor, radius = irisR * 0.50f, center = eye)
                    drawCircle(Color.White, radius = irisR * 0.34f, center = eye + Offset(irisR * 0.34f, -irisR * 0.34f))
                    drawCircle(Color.White.copy(alpha = 0.72f), radius = irisR * 0.16f, center = eye + Offset(-irisR * 0.28f, irisR * 0.28f))
                }
            }

            // Glass-sheen executive glasses for Arjun
            if (isMale) {
                val frameColor = Color(0xFF1C2530)
                val frameStroke = Stroke(width = s * 0.0105f)
                val lensFill = Color.White.copy(alpha = 0.09f)
                drawRoundRect(
                    color = lensFill,
                    topLeft = Offset(headCenter.x - s * 0.106f, headCenter.y - s * 0.040f),
                    size = Size(s * 0.094f, s * 0.070f),
                    cornerRadius = CornerRadius(s * 0.021f),
                )
                drawRoundRect(
                    color = lensFill,
                    topLeft = Offset(headCenter.x + s * 0.012f, headCenter.y - s * 0.040f),
                    size = Size(s * 0.094f, s * 0.070f),
                    cornerRadius = CornerRadius(s * 0.021f),
                )
                drawRoundRect(
                    color = frameColor,
                    topLeft = Offset(headCenter.x - s * 0.106f, headCenter.y - s * 0.040f),
                    size = Size(s * 0.094f, s * 0.070f),
                    cornerRadius = CornerRadius(s * 0.021f),
                    style = frameStroke,
                )
                drawRoundRect(
                    color = frameColor,
                    topLeft = Offset(headCenter.x + s * 0.012f, headCenter.y - s * 0.040f),
                    size = Size(s * 0.094f, s * 0.070f),
                    cornerRadius = CornerRadius(s * 0.021f),
                    style = frameStroke,
                )
                drawLine(Color.White.copy(alpha = 0.48f), Offset(headCenter.x - s * 0.090f, headCenter.y - s * 0.024f), Offset(headCenter.x - s * 0.060f, headCenter.y - s * 0.024f), strokeWidth = s * 0.006f, cap = StrokeCap.Round)
                drawLine(Color.White.copy(alpha = 0.48f), Offset(headCenter.x + s * 0.028f, headCenter.y - s * 0.024f), Offset(headCenter.x + s * 0.056f, headCenter.y - s * 0.024f), strokeWidth = s * 0.006f, cap = StrokeCap.Round)
                drawLine(frameColor, Offset(headCenter.x - s * 0.012f, headCenter.y - s * 0.006f), Offset(headCenter.x + s * 0.012f, headCenter.y - s * 0.006f), strokeWidth = s * 0.010f)
                drawLine(frameColor, Offset(headCenter.x - s * 0.106f, headCenter.y - s * 0.010f), Offset(headCenter.x - s * 0.148f, headCenter.y + s * 0.002f), strokeWidth = s * 0.009f)
                drawLine(frameColor, Offset(headCenter.x + s * 0.106f, headCenter.y - s * 0.010f), Offset(headCenter.x + s * 0.148f, headCenter.y + s * 0.002f), strokeWidth = s * 0.009f)
            }

            // Expressive eyebrows
            val browLiftL = when (gesture) {
                TutorGesture.LISTENING -> -s * 0.016f
                TutorGesture.CELEBRATING -> -s * 0.014f
                TutorGesture.THINKING -> -s * 0.005f
                TutorGesture.SPEAKING -> -abs(sin(speakPhase)) * s * 0.009f
                TutorGesture.COACHING -> -s * 0.008f
                else -> 0f
            }
            val browLiftR = if (gesture == TutorGesture.THINKING) -s * 0.018f else browLiftL
            val browThick = if (isMale) s * 0.015f else s * 0.0115f
            drawLine(hairBase, Offset(headCenter.x - s * 0.084f, headCenter.y - s * 0.052f + browLiftL), Offset(headCenter.x - s * 0.028f, headCenter.y - s * 0.057f + browLiftL), strokeWidth = browThick, cap = StrokeCap.Round)
            drawLine(hairBase, Offset(headCenter.x + s * 0.028f, headCenter.y - s * 0.057f + browLiftR), Offset(headCenter.x + s * 0.084f, headCenter.y - s * 0.052f + browLiftR), strokeWidth = browThick, cap = StrokeCap.Round)

            // Nose contour
            drawArc(
                color = Color(0xFF8C5032).copy(alpha = 0.42f),
                startAngle = 15f,
                sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(headCenter.x - s * 0.014f, headCenter.y + s * 0.022f),
                size = Size(s * 0.028f, s * 0.020f),
                style = Stroke(width = s * 0.008f, cap = StrokeCap.Round),
            )

            // Lip-Sync Mouth
            val mouthY = headCenter.y + s * 0.075f
            when (gesture) {
                TutorGesture.SPEAKING -> {
                    val openness = 0.28f + 0.72f * abs(sin(speakPhase))
                    val mouthW = s * (0.066f + 0.022f * cos(speakPhase * 1.5f))
                    val mouthH = s * (0.018f + 0.044f * openness)
                    drawOval(
                        color = mouthInner,
                        topLeft = Offset(headCenter.x - mouthW / 2f, mouthY - mouthH / 2f),
                        size = Size(mouthW, mouthH),
                    )
                    if (openness > 0.44f) {
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(headCenter.x - mouthW * 0.31f, mouthY - mouthH * 0.40f),
                            size = Size(mouthW * 0.62f, mouthH * 0.26f),
                            cornerRadius = CornerRadius(s * 0.01f),
                        )
                        drawOval(
                            color = tongueColor,
                            topLeft = Offset(headCenter.x - mouthW * 0.28f, mouthY + mouthH * 0.08f),
                            size = Size(mouthW * 0.56f, mouthH * 0.36f),
                        )
                    }
                }
                TutorGesture.CELEBRATING, TutorGesture.WAVING -> {
                    val smilePath = Path().apply {
                        moveTo(headCenter.x - s * 0.052f, mouthY - s * 0.008f)
                        quadraticTo(headCenter.x, mouthY + s * 0.054f, headCenter.x + s * 0.052f, mouthY - s * 0.008f)
                        close()
                    }
                    drawPath(smilePath, color = mouthInner)
                    drawLine(Color.White, Offset(headCenter.x - s * 0.038f, mouthY - s * 0.002f), Offset(headCenter.x + s * 0.038f, mouthY - s * 0.002f), strokeWidth = s * 0.012f, cap = StrokeCap.Round)
                }
                TutorGesture.THINKING -> {
                    drawLine(Color(0xFF9B453F), Offset(headCenter.x - s * 0.026f, mouthY + s * 0.006f), Offset(headCenter.x + s * 0.030f, mouthY - s * 0.004f), strokeWidth = s * 0.012f, cap = StrokeCap.Round)
                }
                TutorGesture.LISTENING -> {
                    drawArc(Color(0xFF9B453F), 15f, 150f, false, Offset(headCenter.x - s * 0.036f, mouthY - s * 0.012f), Size(s * 0.072f, s * 0.030f), style = Stroke(width = s * 0.012f, cap = StrokeCap.Round))
                }
                else -> {
                    drawArc(Color(0xFF9B453F), 12f, 156f, false, Offset(headCenter.x - s * 0.045f, mouthY - s * 0.016f), Size(s * 0.090f, s * 0.038f), style = Stroke(width = s * 0.013f, cap = StrokeCap.Round))
                }
            }
        }

        // 6. Articulated 3D-shaded arms & hands
        val leftShoulder = Offset(cx - shoulderHalfW * 0.78f, torsoTopY + s * 0.07f)
        val rightShoulder = Offset(cx + shoulderHalfW * 0.78f, torsoTopY + s * 0.07f)

        drawTutorHands(
            gesture = gesture,
            leftShoulder = leftShoulder,
            rightShoulder = rightShoulder,
            headCenter = headCenter,
            s = s,
            wavePhase = wavePhase,
            gesturePhase = gesturePhase,
            speakPhase = speakPhase,
            suitBrush = suitBrush,
            skinHighlight = skinHighlight,
            skinShadow = skinShadow,
            sparkleColor = accentGold,
        )

        // 7. Contextual floating cues
        when (gesture) {
            TutorGesture.THINKING -> {
                for (i in 0..2) {
                    val dotAlpha = (0.35f + 0.65f * abs(sin((sparklePhase * 2f * PI.toFloat()) - i * 0.8f)))
                    drawCircle(
                        color = Color(0xFF7FA7F5).copy(alpha = dotAlpha),
                        radius = s * (0.015f + i * 0.008f),
                        center = Offset(headCenter.x + s * (0.19f + i * 0.055f), headCenter.y - s * (0.13f + i * 0.045f)),
                    )
                }
            }
            TutorGesture.CELEBRATING -> {
                val confettiColors = listOf(Color(0xFF4ADE80), accentGold, Color(0xFF2CC8AF), Color(0xFF7FA7F5))
                for (i in 0..5) {
                    val angle = (i * 60f - 15f) * (PI / 180.0).toFloat()
                    val dist = s * (0.28f + 0.08f * sparklePhase)
                    val px = cx + cos(angle) * dist
                    val py = headCenter.y - s * 0.03f + sin(angle) * dist * 0.72f - sparklePhase * s * 0.04f
                    drawSparkleStar(
                        center = Offset(px, py),
                        radius = s * 0.022f * (1f - sparklePhase * 0.3f),
                        color = confettiColors[i % confettiColors.size].copy(alpha = 0.92f - sparklePhase * 0.45f),
                    )
                }
            }
            TutorGesture.COACHING -> {
                drawSparkleStar(
                    center = Offset(headCenter.x + s * 0.28f, headCenter.y - s * 0.02f + sin(gesturePhase) * s * 0.01f),
                    radius = s * (0.026f + 0.006f * abs(sin(gesturePhase * 2f))),
                    color = tutorColors.correctionAccent,
                )
            }
            else -> Unit
        }
    }
}

private fun DrawScope.drawSideAcousticBars(
    cx: Float,
    cy: Float,
    s: Float,
    phase: Float,
    energy: Float,
    color: Color,
) {
    val barWidth = s * 0.015f
    for (side in listOf(-1f, 1f)) {
        for (i in 0..2) {
            val bx = cx + side * s * (0.315f + i * 0.042f)
            val h = s * (0.032f + (0.048f + 0.068f * abs(sin(phase + i * 1.1f + (if (side > 0) 0.5f else 0f)))) * energy)
            drawRoundRect(
                color = color.copy(alpha = (0.85f - i * 0.22f)),
                topLeft = Offset(bx - barWidth / 2f, cy - h / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}

private fun DrawScope.drawTutorHands(
    gesture: TutorGesture,
    leftShoulder: Offset,
    rightShoulder: Offset,
    headCenter: Offset,
    s: Float,
    wavePhase: Float,
    gesturePhase: Float,
    speakPhase: Float,
    suitBrush: Brush,
    skinHighlight: Color,
    skinShadow: Color,
    sparkleColor: Color,
) {
    val armStroke = Stroke(width = s * 0.068f, cap = StrokeCap.Round, join = StrokeJoin.Round)

    fun drawArm(shoulder: Offset, elbow: Offset, wrist: Offset) {
        val path = Path().apply {
            moveTo(shoulder.x, shoulder.y)
            quadraticTo(elbow.x, elbow.y, wrist.x, wrist.y)
        }
        drawPath(path, brush = suitBrush, style = armStroke)
    }

    fun drawOpenHand(wrist: Offset, angleDeg: Float, raisedIndex: Boolean = false) {
        val handBrush = Brush.radialGradient(
            colors = listOf(skinHighlight, skinShadow),
            center = Offset(wrist.x - s * 0.01f, wrist.y - s * 0.02f),
            radius = s * 0.07f,
        )
        rotate(degrees = angleDeg, pivot = wrist) {
            drawOval(brush = handBrush, topLeft = Offset(wrist.x - s * 0.032f, wrist.y - s * 0.042f), size = Size(s * 0.064f, s * 0.068f))
            drawLine(handBrush, Offset(wrist.x - s * 0.022f, wrist.y + s * 0.004f), Offset(wrist.x - s * 0.046f, wrist.y - s * 0.020f), strokeWidth = s * 0.018f, cap = StrokeCap.Round)
            if (raisedIndex) {
                drawLine(handBrush, Offset(wrist.x - s * 0.006f, wrist.y - s * 0.028f), Offset(wrist.x - s * 0.006f, wrist.y - s * 0.078f), strokeWidth = s * 0.017f, cap = StrokeCap.Round)
            } else {
                val offsets = listOf(-0.018f, -0.004f, 0.010f, 0.022f)
                val heights = listOf(0.068f, 0.078f, 0.074f, 0.062f)
                offsets.forEachIndexed { idx, ox ->
                    drawLine(handBrush, Offset(wrist.x + s * ox, wrist.y - s * 0.026f), Offset(wrist.x + s * (ox * 1.15f), wrist.y - s * heights[idx]), strokeWidth = s * 0.014f, cap = StrokeCap.Round)
                }
            }
        }
    }

    when (gesture) {
        TutorGesture.WAVING -> {
            val wrist = Offset(headCenter.x + s * 0.255f + wavePhase * s * 0.032f, headCenter.y - s * 0.015f)
            drawArm(rightShoulder, Offset(rightShoulder.x + s * 0.085f, rightShoulder.y + s * 0.04f), wrist)
            drawOpenHand(wrist, angleDeg = 18f + wavePhase * 22f)
        }
        TutorGesture.LISTENING -> {
            val wrist = Offset(headCenter.x + s * 0.19f, headCenter.y + s * 0.05f)
            drawArm(rightShoulder, Offset(rightShoulder.x + s * 0.08f, rightShoulder.y + s * 0.05f), wrist)
            drawOpenHand(wrist, angleDeg = -28f)
        }
        TutorGesture.THINKING -> {
            val wrist = Offset(headCenter.x + s * 0.06f, headCenter.y + s * 0.145f)
            drawArm(rightShoulder, Offset(rightShoulder.x + s * 0.02f, rightShoulder.y + s * 0.12f), wrist)
            drawOval(
                brush = Brush.radialGradient(listOf(skinHighlight, skinShadow), wrist, s * 0.05f),
                topLeft = Offset(wrist.x - s * 0.032f, wrist.y - s * 0.025f),
                size = Size(s * 0.064f, s * 0.048f),
            )
        }
        TutorGesture.SPEAKING -> {
            val liftL = sin(gesturePhase) * s * 0.038f
            val liftR = sin(gesturePhase + 1.8f) * s * 0.044f
            val wristL = Offset(leftShoulder.x - s * 0.065f - abs(cos(speakPhase)) * s * 0.018f, leftShoulder.y + s * 0.095f + liftL)
            val wristR = Offset(rightShoulder.x + s * 0.072f + abs(sin(speakPhase)) * s * 0.02f, rightShoulder.y + s * 0.085f + liftR)
            drawArm(leftShoulder, Offset(leftShoulder.x - s * 0.075f, leftShoulder.y + s * 0.16f), wristL)
            drawArm(rightShoulder, Offset(rightShoulder.x + s * 0.078f, rightShoulder.y + s * 0.15f), wristR)
            drawOpenHand(wristL, angleDeg = -26f + sin(gesturePhase) * 10f)
            drawOpenHand(wristR, angleDeg = 28f + cos(gesturePhase) * 12f)
        }
        TutorGesture.CELEBRATING -> {
            val bounce = abs(sin(gesturePhase * 2f)) * s * 0.025f
            val wristL = Offset(headCenter.x - s * 0.255f, headCenter.y - s * 0.03f - bounce)
            val wristR = Offset(headCenter.x + s * 0.255f, headCenter.y - s * 0.03f - bounce)
            drawArm(leftShoulder, Offset(leftShoulder.x - s * 0.09f, leftShoulder.y + s * 0.03f), wristL)
            drawArm(rightShoulder, Offset(rightShoulder.x + s * 0.09f, rightShoulder.y + s * 0.03f), wristR)
            drawOpenHand(wristL, angleDeg = -18f)
            drawOpenHand(wristR, angleDeg = 18f)
        }
        TutorGesture.COACHING -> {
            val wrist = Offset(headCenter.x + s * 0.25f, headCenter.y + s * 0.075f + sin(gesturePhase) * s * 0.01f)
            drawArm(rightShoulder, Offset(rightShoulder.x + s * 0.09f, rightShoulder.y + s * 0.06f), wrist)
            drawOpenHand(wrist, angleDeg = 8f, raisedIndex = true)
            drawCircle(sparkleColor.copy(alpha = 0.28f), radius = s * 0.028f, center = Offset(wrist.x - s * 0.002f, wrist.y - s * 0.072f))
        }
        TutorGesture.IDLE -> {
            drawArm(leftShoulder, Offset(leftShoulder.x - s * 0.035f, leftShoulder.y + s * 0.14f), Offset(leftShoulder.x - s * 0.01f, leftShoulder.y + s * 0.24f))
            drawArm(rightShoulder, Offset(rightShoulder.x + s * 0.035f, rightShoulder.y + s * 0.14f), Offset(rightShoulder.x + s * 0.01f, rightShoulder.y + s * 0.24f))
        }
    }
}

private fun DrawScope.drawSparkleStar(
    center: Offset,
    radius: Float,
    color: Color,
) {
    val inner = radius * 0.32f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawPath(path, color = color)
}
