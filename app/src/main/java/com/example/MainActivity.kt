package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.LinguaVoiceTheme
import com.example.ui.viewmodel.PreferencesViewModel

object Routes {
    const val ROUTE_ONBOARDING = "onboarding"
    const val ROUTE_HOME = "home"
    const val ROUTE_SETTINGS = "settings"
    const val ROUTE_CHAT = "chat/{scenarioId}"

    fun chat(scenarioId: String) = "chat/$scenarioId"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LinguaVoiceTheme {
                LinguaVoiceApp()
            }
        }
    }
}

@Composable
fun LinguaVoiceApp(
    preferencesViewModel: PreferencesViewModel = viewModel(),
) {
    val prefsState by preferencesViewModel.uiState.collectAsStateWithLifecycle()

    if (!prefsState.isLoaded) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    val navController = rememberNavController()
    val prefs = prefsState.preferences
    val startDestination = if (prefs.onboardingDone) {
        Routes.ROUTE_HOME
    } else {
        Routes.ROUTE_ONBOARDING
    }

    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 12 } },
        exitTransition = { fadeOut(tween(180)) },
        popEnterTransition = { fadeIn(tween(200)) },
        popExitTransition = { fadeOut(tween(180)) + slideOutHorizontally(tween(180)) { it / 12 } },
    ) {
        composable(Routes.ROUTE_ONBOARDING) {
            SettingsScreen(
                currentPreferences = prefs,
                isOnboarding = true,
                onBackClick = {},
                onSave = { mode, proxyUrl, proxyToken, apiKey, nativeLanguage, voiceAccent, tutorCharacter ->
                    preferencesViewModel.savePreferences(
                        connectionMode = mode,
                        proxyUrl = proxyUrl,
                        proxyAppToken = proxyToken,
                        apiKey = apiKey,
                        nativeLanguage = nativeLanguage,
                        voiceAccent = voiceAccent,
                        tutorCharacter = tutorCharacter,
                        onSaved = {
                            navController.navigate(Routes.ROUTE_HOME) {
                                popUpTo(Routes.ROUTE_ONBOARDING) { inclusive = true }
                            }
                        },
                    )
                },
                onClearKey = { preferencesViewModel.clearApiKey() },
            )
        }

        composable(Routes.ROUTE_HOME) {
            HomeScreen(
                preferences = prefs,
                onScenarioClick = { scenario ->
                    navController.navigate(Routes.chat(scenario.id))
                },
                onSettingsClick = {
                    navController.navigate(Routes.ROUTE_SETTINGS)
                },
            )
        }

        composable(Routes.ROUTE_SETTINGS) {
            SettingsScreen(
                currentPreferences = prefs,
                isOnboarding = false,
                onBackClick = { navController.popBackStack() },
                onSave = { mode, proxyUrl, proxyToken, apiKey, nativeLanguage, voiceAccent, tutorCharacter ->
                    preferencesViewModel.savePreferences(
                        connectionMode = mode,
                        proxyUrl = proxyUrl,
                        proxyAppToken = proxyToken,
                        apiKey = apiKey,
                        nativeLanguage = nativeLanguage,
                        voiceAccent = voiceAccent,
                        tutorCharacter = tutorCharacter,
                    )
                },
                onClearKey = { preferencesViewModel.clearApiKey() },
            )
        }

        composable(
            route = Routes.ROUTE_CHAT,
            arguments = listOf(
                navArgument("scenarioId") { type = NavType.StringType }
            ),
        ) { backStackEntry ->
            val scenarioId = backStackEntry.arguments?.getString("scenarioId").orEmpty()
            ChatScreen(
                scenarioId = scenarioId,
                preferences = prefs,
                onBackClick = { navController.popBackStack() },
                onOpenSettings = { navController.navigate(Routes.ROUTE_SETTINGS) },
                onToggleAccent = { nextAccent ->
                    preferencesViewModel.quickUpdateAccent(nextAccent)
                },
                onSwitchCharacter = { nextCharacter ->
                    preferencesViewModel.quickUpdateCharacter(nextCharacter)
                },
            )
        }
    }
}
