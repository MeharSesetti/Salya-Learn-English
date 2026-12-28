package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.model.MessageSender
import com.example.data.model.TutorCharacter
import com.example.data.model.TutorPreferences
import com.example.data.model.VoiceAccent
import com.example.speech.SpeechController
import com.example.speech.TtsController
import com.example.ui.components.TutorGesture
import com.example.ui.viewmodel.ChatEffect
import com.example.ui.viewmodel.ChatViewModel
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    scenarioId: String,
    preferences: TutorPreferences,
    onBackClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleAccent: (VoiceAccent) -> Unit,
    onSwitchCharacter: (TutorCharacter) -> Unit,
) {
    val context = LocalContext.current
    val chatViewModel: ChatViewModel = viewModel(
        key = "chat_$scenarioId",
        factory = ChatViewModel.factory(scenarioId),
    )
    val uiState by chatViewModel.uiState.collectAsStateWithLifecycle()
    val latestPreferences by rememberUpdatedState(preferences)

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var showRestartDialog by remember { mutableStateOf(false) }
    var liveFlowEnabled by remember { mutableStateOf(true) }
    var sessionFlowActive by remember { mutableStateOf(false) }
    var wasTutorSpeaking by remember { mutableStateOf(false) }

    val ttsController = remember(context) { TtsController(context) }
    val ttsState by ttsController.state.collectAsStateWithLifecycle()

    val speechController = remember(context) {
        SpeechController(
            context = context,
            onFinalTranscript = { transcript ->
                chatViewModel.sendUserMessage(transcript, latestPreferences)
            },
        )
    }
    val speechState by speechController.state.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            ttsController.stop()
            speechController.startListening(latestPreferences.voiceAccent.bcp47)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            speechController.destroy()
            ttsController.shutdown()
        }
    }

    // Automatically speak new AI tutor replies aloud
    LaunchedEffect(chatViewModel) {
        chatViewModel.effects.collect { effect ->
            when (effect) {
                is ChatEffect.SpeakReply -> {
                    ttsController.speak(
                        messageId = effect.messageId,
                        text = effect.text,
                        accent = latestPreferences.voiceAccent,
                        character = latestPreferences.tutorCharacter,
                    )
                }
            }
        }
    }

    // Brief welcoming wave when opening or restarting a scenario
    var showGreetingWave by remember(uiState.messages.firstOrNull()?.id) { mutableStateOf(true) }
    LaunchedEffect(uiState.messages.firstOrNull()?.id) {
        showGreetingWave = true
        delay(2800L)
        showGreetingWave = false
    }

    val latestTutorMessage = remember(uiState.messages) {
        uiState.messages.lastOrNull { it.sender == MessageSender.TUTOR }
    }
    val latestUserMessage = remember(uiState.messages) {
        uiState.messages.lastOrNull { it.sender == MessageSender.USER }
    }

    // Drive Salya/Arjun's live gesture seamlessly from speech, AI, and feedback state
    val isTutorSpeaking = ttsState.speakingMessageId != null

    // Hands-free Live Flow: gently reopen mic shortly after tutor finishes speaking
    LaunchedEffect(isTutorSpeaking, liveFlowEnabled, sessionFlowActive, uiState.isThinking, uiState.isTypingMode) {
        if (wasTutorSpeaking && !isTutorSpeaking &&
            liveFlowEnabled && sessionFlowActive &&
            hasMicPermission && !uiState.isTypingMode &&
            !uiState.isThinking && uiState.errorMessage == null
        ) {
            delay(450L)
            if (!speechController.state.value.isListening &&
                ttsController.state.value.speakingMessageId == null &&
                liveFlowEnabled && sessionFlowActive && !uiState.isThinking
            ) {
                speechController.startListening(latestPreferences.voiceAccent.bcp47)
            }
        }
        wasTutorSpeaking = isTutorSpeaking
    }

    val activeGesture = when {
        speechState.isListening -> TutorGesture.LISTENING
        uiState.isThinking -> TutorGesture.THINKING
        isTutorSpeaking -> TutorGesture.SPEAKING
        uiState.messages.size == 1 && showGreetingWave -> TutorGesture.WAVING
        latestTutorMessage?.showPerfectBadge == true -> TutorGesture.CELEBRATING
        latestTutorMessage?.corrected?.isNotBlank() == true -> TutorGesture.COACHING
        else -> TutorGesture.IDLE
    }

    // Auto-scroll to latest message in transcript view
    val listState = rememberLazyListState()
    LaunchedEffect(uiState.messages.size, uiState.isThinking, uiState.errorMessage, uiState.isStageView) {
        if (!uiState.isStageView) {
            val lastIndex = uiState.messages.size +
                (if (uiState.isThinking) 1 else 0) +
                (if (uiState.errorMessage != null) 1 else 0) - 1
            if (lastIndex >= 0) {
                listState.animateScrollToItem(lastIndex)
            }
        }
    }

    if (showRestartDialog) {
        AlertDialog(
            onDismissRequest = { showRestartDialog = false },
            title = { Text(stringResource(R.string.chat_restart_confirm_title)) },
            text = { Text(stringResource(R.string.chat_restart_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRestartDialog = false
                        sessionFlowActive = false
                        speechController.cancel()
                        ttsController.stop()
                        chatViewModel.restartConversation()
                    },
                    modifier = Modifier.testTag("chat_restart_confirm_button"),
                ) {
                    Text(stringResource(R.string.chat_restart_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestartDialog = false }) {
                    Text(stringResource(R.string.chat_cancel))
                }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            sessionFlowActive = false
                            speechController.cancel()
                            ttsController.stop()
                            onBackClick()
                        },
                        modifier = Modifier.testTag("chat_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = stringResource(uiState.scenario.titleRes),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${stringResource(R.string.chat_tutor_role)} · ${preferences.nativeLanguage.englishName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    // Tutor Stage / Transcript toggle pill
                    Surface(
                        onClick = { chatViewModel.setStageView(!uiState.isStageView) },
                        shape = RoundedCornerShape(100.dp),
                        color = if (uiState.isStageView) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier.testTag("chat_view_mode_toggle"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = if (uiState.isStageView) Icons.Rounded.Forum else Icons.Rounded.Face,
                                contentDescription = stringResource(R.string.chat_mode_toggle_cd),
                                tint = if (uiState.isStageView) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = stringResource(
                                    if (uiState.isStageView) R.string.chat_mode_transcript else R.string.chat_mode_tutor
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (uiState.isStageView) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Surface(
                        onClick = {
                            val next = if (preferences.voiceAccent == VoiceAccent.US) VoiceAccent.IN else VoiceAccent.US
                            onToggleAccent(next)
                        },
                        shape = RoundedCornerShape(100.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.testTag("chat_accent_toggle"),
                    ) {
                        Text(
                            text = preferences.voiceAccent.shortLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        )
                    }
                    IconButton(
                        onClick = { showRestartDialog = true },
                        modifier = Modifier.testTag("chat_restart_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.action_clear_chat),
                        )
                    }
                },
            )
        },
        bottomBar = {
            VoiceComposerDock(
                isListening = speechState.isListening,
                isThinking = uiState.isThinking,
                partialTranscript = speechState.partialTranscript,
                rmsLevel = speechState.rmsLevel,
                isTypingMode = uiState.isTypingMode,
                draftText = uiState.draftText,
                liveFlowEnabled = liveFlowEnabled,
                onToggleLiveFlow = {
                    liveFlowEnabled = !liveFlowEnabled
                    if (!liveFlowEnabled) sessionFlowActive = false
                },
                onToggleTypingMode = {
                    if (!uiState.isTypingMode) {
                        sessionFlowActive = false
                        speechController.cancel()
                    }
                    chatViewModel.setTypingMode(!uiState.isTypingMode)
                },
                onDraftChanged = { chatViewModel.updateDraftText(it) },
                onSendTyped = {
                    sessionFlowActive = false
                    ttsController.stop()
                    chatViewModel.sendUserMessage(uiState.draftText, preferences)
                },
                onStartListening = {
                    ttsController.stop()
                    sessionFlowActive = liveFlowEnabled
                    if (hasMicPermission) {
                        speechController.startListening(preferences.voiceAccent.bcp47)
                    } else {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                onStopListening = { disarmFlow ->
                    if (disarmFlow) sessionFlowActive = false
                    speechController.stopListening()
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
            ) {
                // Missing connection reminder strip
                AnimatedVisibility(visible = !preferences.isConfigured) {
                    Surface(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("chat_missing_key_banner"),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Key,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.chat_missing_connection_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    text = stringResource(R.string.chat_missing_connection_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                )
                            }
                            TextButton(onClick = onOpenSettings) {
                                Text(stringResource(R.string.action_open_settings))
                            }
                        }
                    }
                }

                // Microphone permission notice
                AnimatedVisibility(visible = !hasMicPermission && !uiState.isTypingMode) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MicOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.chat_mic_permission_title),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = stringResource(R.string.chat_mic_permission_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                modifier = Modifier.testTag("chat_grant_mic_button"),
                            ) {
                                Text(stringResource(R.string.chat_mic_permission_button))
                            }
                        }
                    }
                }

                // Speech recognizer transient message
                val sttError = speechState.errorMessage
                AnimatedVisibility(visible = sttError != null) {
                    sttError?.let { msg ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { speechController.clearError() }) {
                                    Text(stringResource(R.string.action_dismiss))
                                }
                            }
                        }
                    }
                }

                // Main stage OR transcript content
                if (uiState.isStageView) {
                    Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        TutorStageView(
                            character = preferences.tutorCharacter,
                            gesture = activeGesture,
                            rmsLevel = speechState.rmsLevel,
                            latestTutorMessage = latestTutorMessage,
                            latestUserMessage = latestUserMessage,
                            liveUserTranscript = speechState.partialTranscript,
                            isListening = speechState.isListening,
                            isThinking = uiState.isThinking,
                            isSpeaking = isTutorSpeaking,
                            onReplayLatest = {
                                val latest = latestTutorMessage ?: return@TutorStageView
                                if (ttsState.speakingMessageId == latest.id) {
                                    ttsController.stop()
                                } else {
                                    ttsController.speak(
                                        messageId = latest.id,
                                        text = latest.text,
                                        accent = preferences.voiceAccent,
                                        character = preferences.tutorCharacter,
                                    )
                                }
                            },
                            onSwitchCharacter = {
                                val next = if (preferences.tutorCharacter == TutorCharacter.FEMALE) {
                                    TutorCharacter.MALE
                                } else {
                                    TutorCharacter.FEMALE
                                }
                                onSwitchCharacter(next)
                            },
                            modifier = Modifier.weight(1f),
                        )

                        val stageError = uiState.errorMessage
                        if (stageError != null) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stageError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (uiState.isAuthError) {
                                        TextButton(onClick = onOpenSettings) {
                                            Text(
                                                text = stringResource(R.string.action_open_settings),
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                            )
                                        }
                                    } else if (uiState.failedTranscript != null) {
                                        TextButton(onClick = { chatViewModel.retryFailedTurn(preferences) }) {
                                            Text(
                                                text = stringResource(R.string.action_retry),
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(uiState.messages, key = { it.id }) { msg ->
                            when (msg.sender) {
                                MessageSender.USER -> UserChatBubble(message = msg)
                                MessageSender.TUTOR -> {
                                    val isSpeaking = ttsState.speakingMessageId == msg.id
                                    TutorChatBubble(
                                        message = msg,
                                        isSpeaking = isSpeaking,
                                        onReplayClick = {
                                            if (isSpeaking) {
                                                ttsController.stop()
                                            } else {
                                                ttsController.speak(
                                                    messageId = msg.id,
                                                    text = msg.text,
                                                    accent = preferences.voiceAccent,
                                                    character = preferences.tutorCharacter,
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        if (uiState.isThinking) {
                            item(key = "thinking_indicator") {
                                ThinkingIndicatorBubble()
                            }
                        }

                        val errorMsg = uiState.errorMessage
                        if (errorMsg != null) {
                            item(key = "gemini_error_card") {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ErrorOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = stringResource(R.string.chat_error_prefix),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                            )
                                        }
                                        Text(
                                            text = errorMsg,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (uiState.isAuthError) {
                                                Button(
                                                    onClick = onOpenSettings,
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = MaterialTheme.colorScheme.onErrorContainer,
                                                        contentColor = MaterialTheme.colorScheme.errorContainer,
                                                    ),
                                                    modifier = Modifier.testTag("chat_error_settings_button"),
                                                ) {
                                                    Text(stringResource(R.string.action_open_settings))
                                                }
                                            } else if (uiState.failedTranscript != null) {
                                                Button(
                                                    onClick = { chatViewModel.retryFailedTurn(preferences) },
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = MaterialTheme.colorScheme.onErrorContainer,
                                                        contentColor = MaterialTheme.colorScheme.errorContainer,
                                                    ),
                                                    modifier = Modifier.testTag("chat_error_retry_button"),
                                                ) {
                                                    Text(stringResource(R.string.action_retry))
                                                }
                                            }
                                            TextButton(onClick = { chatViewModel.dismissError() }) {
                                                Text(
                                                    text = stringResource(R.string.action_dismiss),
                                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Helpful quick-start reply chips on the very first turn
                AnimatedVisibility(visible = uiState.messages.size == 1 && !uiState.isThinking) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        uiState.scenario.quickReplies.forEachIndexed { idx, prompt ->
                            SuggestionChip(
                                onClick = {
                                    ttsController.stop()
                                    chatViewModel.sendUserMessage(prompt, preferences)
                                },
                                label = { Text(prompt, maxLines = 1) },
                                shape = RoundedCornerShape(100.dp),
                                colors = SuggestionChipDefaults.suggestionChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.testTag("quick_reply_chip_$idx"),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceComposerDock(
    isListening: Boolean,
    isThinking: Boolean,
    partialTranscript: String,
    rmsLevel: Float,
    isTypingMode: Boolean,
    draftText: String,
    liveFlowEnabled: Boolean,
    onToggleLiveFlow: () -> Unit,
    onToggleTypingMode: () -> Unit,
    onDraftChanged: (String) -> Unit,
    onSendTyped: () -> Unit,
    onStartListening: () -> Unit,
    onStopListening: (disarmFlow: Boolean) -> Unit,
) {
    val micScale by animateFloatAsState(
        targetValue = if (isListening) 1.08f + (rmsLevel * 0.22f) else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 360f),
        label = "mic_pulse",
    )
    val micCd = stringResource(
        if (isListening) R.string.chat_stop_listening_cd else R.string.chat_speak_cd
    )
    val liveFlowCd = stringResource(R.string.chat_live_flow_cd)

    val currentIsListening by rememberUpdatedState(isListening)
    val currentOnStart by rememberUpdatedState(onStartListening)
    val currentOnStop by rememberUpdatedState(onStopListening)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding(),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Live speech-to-text preview strip when listening
            AnimatedVisibility(
                visible = isListening,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .testTag("chat_live_preview_card"),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = partialTranscript.ifBlank { stringResource(R.string.chat_listening) },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = isTypingMode,
                label = "voice_or_typing_dock",
            ) { typing ->
                if (typing) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IconButton(
                            onClick = onToggleTypingMode,
                            modifier = Modifier.testTag("chat_switch_to_voice_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = stringResource(R.string.chat_voice_toggle_cd),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        OutlinedTextField(
                            value = draftText,
                            onValueChange = onDraftChanged,
                            placeholder = { Text(stringResource(R.string.chat_type_placeholder)) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_text_input"),
                            maxLines = 3,
                            shape = RoundedCornerShape(24.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (draftText.isNotBlank() && !isThinking) onSendTyped()
                                }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            ),
                        )
                        val canSend = draftText.isNotBlank() && !isThinking
                        IconButton(
                            onClick = onSendTyped,
                            enabled = canSend,
                            modifier = Modifier.testTag("chat_send_text_button"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (canSend) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        }
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = stringResource(R.string.chat_send_cd),
                                    tint = if (canSend) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Left Live Flow hands-free toggle (weighted so mic stays centered)
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Surface(
                                onClick = onToggleLiveFlow,
                                shape = RoundedCornerShape(100.dp),
                                color = if (liveFlowEnabled) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                modifier = Modifier
                                    .testTag("chat_live_flow_toggle")
                                    .semantics {
                                        contentDescription = liveFlowCd
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        tint = if (liveFlowEnabled) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = stringResource(
                                            if (liveFlowEnabled) R.string.chat_live_flow_on else R.string.chat_live_flow_off
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (liveFlowEnabled) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(92.dp),
                            ) {
                                if (isListening) {
                                    Box(
                                        modifier = Modifier
                                            .size(76.dp)
                                            .scale(micScale)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.24f)),
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isListening -> MaterialTheme.colorScheme.secondary
                                                isThinking -> MaterialTheme.colorScheme.surfaceContainerHigh
                                                else -> MaterialTheme.colorScheme.primary
                                            }
                                        )
                                        .testTag("chat_mic_button")
                                        .semantics {
                                            role = Role.Button
                                            contentDescription = micCd
                                        }
                                        .pointerInput(isThinking) {
                                            if (isThinking) return@pointerInput
                                            detectTapGestures(
                                                onPress = {
                                                    val pressStartedAt = System.currentTimeMillis()
                                                    val startedInThisPress = !currentIsListening
                                                    if (startedInThisPress) {
                                                        currentOnStart()
                                                    }
                                                    val released = tryAwaitRelease()
                                                    val heldMillis = System.currentTimeMillis() - pressStartedAt
                                                    if (released) {
                                                        if (startedInThisPress && heldMillis >= 400L) {
                                                            // Hold-to-speak: finish this turn while keeping Live Flow active
                                                            currentOnStop(false)
                                                        } else if (!startedInThisPress) {
                                                            // Explicit tap-to-toggle off: pause Live Flow
                                                            currentOnStop(true)
                                                        }
                                                    }
                                                }
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                        contentDescription = null,
                                        tint = when {
                                            isListening -> MaterialTheme.colorScheme.onSecondary
                                            isThinking -> MaterialTheme.colorScheme.onSurfaceVariant
                                            else -> MaterialTheme.colorScheme.onPrimary
                                        },
                                        modifier = Modifier.size(32.dp),
                                    )
                                }
                            }

                            Text(
                                text = when {
                                    isListening -> stringResource(R.string.chat_listening)
                                    isThinking -> stringResource(R.string.chat_thinking)
                                    liveFlowEnabled -> stringResource(R.string.chat_live_flow_hint)
                                    else -> stringResource(R.string.chat_hold_or_tap_hint)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isListening) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }

                        // Right keyboard fallback button (weighted so mic stays centered)
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            IconButton(
                                onClick = onToggleTypingMode,
                                modifier = Modifier.testTag("chat_switch_to_typing_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Keyboard,
                                    contentDescription = stringResource(R.string.chat_type_toggle_cd),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
