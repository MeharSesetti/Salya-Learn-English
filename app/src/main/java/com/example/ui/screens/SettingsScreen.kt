package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ConnectionMode
import com.example.data.model.NativeLanguage
import com.example.data.model.TutorCharacter
import com.example.data.model.TutorPreferences
import com.example.data.model.VoiceAccent
import com.example.ui.components.TutorGesture
import com.example.ui.components.VirtualTutorCanvas
import com.example.ui.theme.LocalTutorColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    currentPreferences: TutorPreferences,
    isOnboarding: Boolean,
    onBackClick: () -> Unit,
    onSave: (
        connectionMode: ConnectionMode,
        proxyUrl: String,
        proxyAppToken: String,
        apiKey: String,
        nativeLanguage: NativeLanguage,
        voiceAccent: VoiceAccent,
        tutorCharacter: TutorCharacter,
    ) -> Unit,
    onClearKey: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val tutorColors = LocalTutorColors.current

    var connectionMode by remember(currentPreferences.connectionMode) {
        mutableStateOf(currentPreferences.connectionMode)
    }
    var proxyUrlInput by rememberSaveable(currentPreferences.proxyUrl) {
        mutableStateOf(currentPreferences.proxyUrl)
    }
    var proxyTokenInput by rememberSaveable(currentPreferences.proxyAppToken) {
        mutableStateOf(currentPreferences.proxyAppToken)
    }
    var apiKeyInput by rememberSaveable(currentPreferences.apiKey) {
        mutableStateOf(currentPreferences.apiKey)
    }
    var selectedLanguage by remember(currentPreferences.nativeLanguage) {
        mutableStateOf(currentPreferences.nativeLanguage)
    }
    var selectedAccent by remember(currentPreferences.voiceAccent) {
        mutableStateOf(currentPreferences.voiceAccent)
    }
    var selectedCharacter by remember(currentPreferences.tutorCharacter) {
        mutableStateOf(currentPreferences.tutorCharacter)
    }
    var showApiKey by rememberSaveable { mutableStateOf(false) }
    var showProxyToken by rememberSaveable { mutableStateOf(false) }
    var languageMenuExpanded by remember { mutableStateOf(false) }

    val savedToast = stringResource(R.string.action_saved)
    val browserError = stringResource(R.string.settings_browser_error)

    val isReadyBadge = when (connectionMode) {
        ConnectionMode.PROXY -> proxyUrlInput.trim().startsWith("https://", ignoreCase = true)
        ConnectionMode.BYOK -> apiKeyInput.trim().isNotEmpty()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    if (!isOnboarding) {
                        IconButton(
                            onClick = onBackClick,
                            modifier = Modifier.testTag("settings_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // Choose Your Virtual Tutor (Professional Female Salya / Professional Male Arjun)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(R.string.settings_character_section),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TutorCharacter.entries.forEach { character ->
                                val isSelected = selectedCharacter == character
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("tutor_character_card_${character.id}")
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable { selectedCharacter = character },
                                    shape = RoundedCornerShape(20.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        },
                                    ),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                                        ) {
                                            VirtualTutorCanvas(
                                                gesture = if (isSelected) TutorGesture.WAVING else TutorGesture.IDLE,
                                                rmsLevel = 0f,
                                                character = character,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                            if (isSelected) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(6.dp)
                                                        .size(22.dp)
                                                        .clip(CircleShape)
                                                        .background(MaterialTheme.colorScheme.primary),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.CheckCircle,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimary,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = stringResource(character.roleLabelRes),
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                        )
                                        Text(
                                            text = stringResource(character.styleDescRes),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Connection Mode: Free Cloudflare Worker Proxy vs Own Gemini API Key
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = if (connectionMode == ConnectionMode.PROXY) {
                                        Icons.Rounded.Cloud
                                    } else {
                                        Icons.Rounded.Key
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = stringResource(R.string.settings_connection_section),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(100.dp),
                                color = if (isReadyBadge) tutorColors.perfectGreenContainer else tutorColors.correctionContainer,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (isReadyBadge) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = tutorColors.perfectGreen,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                    Text(
                                        text = when {
                                            isReadyBadge && connectionMode == ConnectionMode.PROXY ->
                                                stringResource(R.string.home_proxy_ready_badge)
                                            isReadyBadge ->
                                                stringResource(R.string.home_key_ready_badge)
                                            else ->
                                                stringResource(R.string.home_key_missing_badge)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isReadyBadge) tutorColors.perfectGreen else tutorColors.correctionAccent,
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilterChip(
                                selected = connectionMode == ConnectionMode.PROXY,
                                onClick = { connectionMode = ConnectionMode.PROXY },
                                label = { Text(stringResource(R.string.settings_mode_proxy), maxLines = 1) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("mode_chip_proxy"),
                                shape = RoundedCornerShape(14.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            )
                            FilterChip(
                                selected = connectionMode == ConnectionMode.BYOK,
                                onClick = { connectionMode = ConnectionMode.BYOK },
                                label = { Text(stringResource(R.string.settings_mode_byok), maxLines = 1) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("mode_chip_byok"),
                                shape = RoundedCornerShape(14.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            )
                        }

                        AnimatedVisibility(visible = connectionMode == ConnectionMode.PROXY) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = proxyUrlInput,
                                    onValueChange = { proxyUrlInput = it },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_proxy_url_input"),
                                    label = { Text(stringResource(R.string.settings_proxy_url_label)) },
                                    placeholder = { Text(stringResource(R.string.settings_proxy_url_placeholder)) },
                                    supportingText = { Text(stringResource(R.string.settings_proxy_url_helper)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                    ),
                                )

                                OutlinedTextField(
                                    value = proxyTokenInput,
                                    onValueChange = { proxyTokenInput = it },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_proxy_token_input"),
                                    label = { Text(stringResource(R.string.settings_proxy_token_label)) },
                                    placeholder = { Text(stringResource(R.string.settings_proxy_token_placeholder)) },
                                    singleLine = true,
                                    visualTransformation = if (showProxyToken) {
                                        VisualTransformation.None
                                    } else {
                                        PasswordVisualTransformation()
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    trailingIcon = {
                                        IconButton(onClick = { showProxyToken = !showProxyToken }) {
                                            Icon(
                                                imageVector = if (showProxyToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                contentDescription = null,
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                    ),
                                )

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = tutorColors.tipContainer,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Info,
                                                contentDescription = null,
                                                tint = tutorColors.tipAccent,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = stringResource(R.string.settings_proxy_setup_title),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = tutorColors.onTipContainer,
                                            )
                                        }
                                        Text(
                                            text = stringResource(R.string.settings_proxy_step_1),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tutorColors.onTipContainer,
                                        )
                                        Text(
                                            text = stringResource(R.string.settings_proxy_step_2),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tutorColors.onTipContainer,
                                        )
                                        Text(
                                            text = stringResource(R.string.settings_proxy_step_3),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tutorColors.onTipContainer,
                                        )
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = connectionMode == ConnectionMode.BYOK) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = apiKeyInput,
                                    onValueChange = { apiKeyInput = it },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_api_key_input"),
                                    label = { Text(stringResource(R.string.settings_api_key_label)) },
                                    placeholder = { Text(stringResource(R.string.settings_api_key_placeholder)) },
                                    supportingText = { Text(stringResource(R.string.settings_api_key_helper)) },
                                    singleLine = true,
                                    visualTransformation = if (showApiKey) {
                                        VisualTransformation.None
                                    } else {
                                        PasswordVisualTransformation()
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    trailingIcon = {
                                        IconButton(
                                            onClick = { showApiKey = !showApiKey },
                                            modifier = Modifier.testTag("settings_toggle_key_visibility"),
                                        ) {
                                            Icon(
                                                imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                contentDescription = stringResource(
                                                    if (showApiKey) R.string.settings_api_key_hide else R.string.settings_api_key_show
                                                ),
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                    ),
                                )

                                if (currentPreferences.hasApiKey) {
                                    TextButton(
                                        onClick = {
                                            apiKeyInput = ""
                                            onClearKey()
                                        },
                                        modifier = Modifier
                                            .align(Alignment.End)
                                            .testTag("settings_clear_key_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.size(6.dp))
                                        Text(stringResource(R.string.settings_api_key_clear))
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = tutorColors.tipContainer,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Info,
                                                contentDescription = null,
                                                tint = tutorColors.tipAccent,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = stringResource(R.string.settings_how_to_get_key),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = tutorColors.onTipContainer,
                                            )
                                        }
                                        Text(stringResource(R.string.settings_step_1), style = MaterialTheme.typography.bodySmall, color = tutorColors.onTipContainer)
                                        Text(stringResource(R.string.settings_step_2), style = MaterialTheme.typography.bodySmall, color = tutorColors.onTipContainer)
                                        Text(stringResource(R.string.settings_step_3), style = MaterialTheme.typography.bodySmall, color = tutorColors.onTipContainer)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        TextButton(
                                            onClick = {
                                                try {
                                                    val intent = Intent(
                                                        Intent.ACTION_VIEW,
                                                        Uri.parse("https://aistudio.google.com/apikey"),
                                                    )
                                                    context.startActivity(intent)
                                                } catch (_: Exception) {
                                                    scope.launch { snackbarHostState.showSnackbar(browserError) }
                                                }
                                            },
                                            modifier = Modifier.testTag("settings_open_ai_studio_button"),
                                        ) {
                                            Text(stringResource(R.string.action_get_free_key), color = tutorColors.tipAccent)
                                            Spacer(modifier = Modifier.size(6.dp))
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                contentDescription = null,
                                                tint = tutorColors.tipAccent,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Native Language & Voice Accent section
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Translate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(R.string.settings_language_section),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }

                        ExposedDropdownMenuBox(
                            expanded = languageMenuExpanded,
                            onExpandedChange = { languageMenuExpanded = it },
                        ) {
                            OutlinedTextField(
                                value = "${selectedLanguage.englishName} (${selectedLanguage.nativeLabel})",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(stringResource(R.string.settings_language_label)) },
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = languageMenuExpanded)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                    .testTag("settings_language_dropdown"),
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                ),
                            )
                            ExposedDropdownMenu(
                                expanded = languageMenuExpanded,
                                onDismissRequest = { languageMenuExpanded = false },
                            ) {
                                NativeLanguage.entries.forEach { lang ->
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(lang.englishName, style = MaterialTheme.typography.bodyLarge)
                                                Text(lang.nativeLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        },
                                        onClick = {
                                            selectedLanguage = lang
                                            languageMenuExpanded = false
                                        },
                                        modifier = Modifier.testTag("language_option_${lang.id}"),
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(R.string.settings_accent_section),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            VoiceAccent.entries.forEach { accent ->
                                val isSelected = selectedAccent == accent
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { selectedAccent = accent },
                                    label = { Text(stringResource(accent.labelRes), maxLines = 1) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("accent_chip_${accent.shortLabel}"),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                )
                            }
                        }
                    }
                }

                // Local privacy note
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.settings_privacy_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Button(
                    onClick = {
                        onSave(
                            connectionMode,
                            proxyUrlInput.trim(),
                            proxyTokenInput.trim(),
                            apiKeyInput.trim(),
                            selectedLanguage,
                            selectedAccent,
                            selectedCharacter,
                        )
                        if (!isOnboarding) {
                            scope.launch { snackbarHostState.showSnackbar(savedToast) }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("settings_save_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(
                        text = stringResource(
                            if (isOnboarding) R.string.action_get_started else R.string.action_save
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}
