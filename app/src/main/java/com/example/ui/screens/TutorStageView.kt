package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ChatMessage
import com.example.data.model.TutorCharacter
import com.example.ui.components.TutorGesture
import com.example.ui.components.VirtualTutorCanvas
import com.example.ui.theme.LocalTutorColors

@Composable
fun TutorStageView(
    character: TutorCharacter,
    gesture: TutorGesture,
    rmsLevel: Float,
    latestTutorMessage: ChatMessage?,
    latestUserMessage: ChatMessage?,
    liveUserTranscript: String,
    isListening: Boolean,
    isThinking: Boolean,
    isSpeaking: Boolean,
    onReplayLatest: () -> Unit,
    onSwitchCharacter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tutorColors = LocalTutorColors.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Animated Salya / Arjun stage frame
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp)
                .height(268.dp)
                .testTag("virtual_tutor_stage"),
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 1.dp,
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                VirtualTutorCanvas(
                    gesture = gesture,
                    rmsLevel = rmsLevel,
                    character = character,
                    modifier = Modifier.fillMaxSize(),
                )

                // Gesture status chip floating cleanly at top of stage
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                        .testTag("tutor_gesture_badge"),
                    shape = RoundedCornerShape(100.dp),
                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val (chipIcon, chipTint) = when (gesture) {
                            TutorGesture.WAVING -> Icons.Rounded.WavingHand to MaterialTheme.colorScheme.primary
                            TutorGesture.LISTENING -> Icons.Rounded.Mic to MaterialTheme.colorScheme.secondary
                            TutorGesture.THINKING -> Icons.Rounded.Psychology to tutorColors.tipAccent
                            TutorGesture.SPEAKING -> Icons.Rounded.GraphicEq to MaterialTheme.colorScheme.primary
                            TutorGesture.CELEBRATING -> Icons.Rounded.CheckCircle to tutorColors.perfectGreen
                            TutorGesture.COACHING -> Icons.Rounded.AutoFixHigh to tutorColors.correctionAccent
                            TutorGesture.IDLE -> Icons.Rounded.VolumeUp to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Icon(
                            imageVector = chipIcon,
                            contentDescription = null,
                            tint = chipTint,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "${character.displayName} · ${stringResource(gesture.labelRes)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                // Quick character swap button (Salya <-> Arjun)
                IconButton(
                    onClick = onSwitchCharacter,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 4.dp)
                        .testTag("stage_switch_character_button"),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.9f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = stringResource(R.string.tutor_switch_cd),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Live tutor speech caption with replay button
        if (latestTutorMessage != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                tonalElevation = 1.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isThinking) stringResource(R.string.chat_thinking) else latestTutorMessage.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isThinking) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onReplayLatest,
                        enabled = !isThinking,
                        modifier = Modifier.testTag("stage_replay_button"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSpeaking) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    }
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                                contentDescription = stringResource(
                                    if (isSpeaking) R.string.chat_stop_audio_cd else R.string.chat_replay_cd
                                ),
                                tint = if (isSpeaking) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
        }

        // User's live or last spoken phrase pill
        val userEchoText = when {
            isListening && liveUserTranscript.isNotBlank() -> liveUserTranscript
            latestUserMessage != null -> latestUserMessage.text
            else -> ""
        }
        AnimatedVisibility(
            visible = userEchoText.isNotBlank(),
            enter = fadeIn() + slideInVertically { it / 4 },
            exit = fadeOut(),
        ) {
            Text(
                text = "“$userEchoText”",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(top = 10.dp, start = 12.dp, end = 12.dp)
                    .fillMaxWidth()
                    .widthIn(max = 480.dp),
            )
        }

        // Instant Grammar Correction / Perfect Badge & Native-Language Tip Cards
        val showCorrection = !isThinking && latestTutorMessage != null && latestTutorMessage.corrected.isNotBlank()
        val showPerfect = !isThinking && latestTutorMessage != null && latestTutorMessage.corrected.isBlank() && latestTutorMessage.showPerfectBadge
        val showTip = !isThinking && latestTutorMessage != null && latestTutorMessage.tip.isNotBlank()

        AnimatedVisibility(
            visible = showCorrection || showPerfect || showTip,
            enter = fadeIn() + slideInVertically { it / 3 },
            exit = fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showCorrection && latestTutorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = tutorColors.correctionContainer,
                        border = BorderStroke(1.dp, tutorColors.correctionAccent.copy(alpha = 0.25f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoFixHigh,
                                contentDescription = null,
                                tint = tutorColors.correctionAccent,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(18.dp),
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.chat_correction_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tutorColors.correctionAccent,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = latestTutorMessage.corrected,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = tutorColors.onCorrectionContainer,
                                )
                            }
                        }
                    }
                } else if (showPerfect) {
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = tutorColors.perfectGreenContainer,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = tutorColors.perfectGreen,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = stringResource(R.string.chat_perfect_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = tutorColors.perfectGreen,
                            )
                        }
                    }
                }

                if (showTip && latestTutorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = tutorColors.tipContainer,
                        border = BorderStroke(1.dp, tutorColors.tipAccent.copy(alpha = 0.2f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lightbulb,
                                contentDescription = null,
                                tint = tutorColors.tipAccent,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(18.dp),
                            )
                            Column {
                                Text(
                                    text = stringResource(
                                        R.string.chat_tip_label,
                                        latestTutorMessage.nativeLanguageName.ifBlank { "Native" },
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tutorColors.tipAccent,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = latestTutorMessage.tip,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tutorColors.onTipContainer,
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
    }
}
