package com.aitouchingworld.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.aitouchingworld.app.ui.capabilities.CapabilitiesScreen
import com.aitouchingworld.app.ui.capture.CaptureScreen
import com.aitouchingworld.app.ui.debug.DebugScreen
import com.aitouchingworld.app.ui.home.HomeScreen
import com.aitouchingworld.app.ui.memory.MemoryScreen
import com.aitouchingworld.app.ui.model.ModelConfigScreen
import com.aitouchingworld.app.ui.result.ResultScreen
import com.aitouchingworld.app.ui.sensors.SensorsScreen

@Composable
fun AppNavHost(viewModel: AppViewModel) {
    val navController = rememberNavController()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val captureRequests by viewModel.captureRequests.collectAsStateWithLifecycle()
    var lastHandledCapture by rememberSaveable { mutableStateOf(0) }

    LaunchedEffect(captureRequests) {
        if (captureRequests > lastHandledCapture) {
            lastHandledCapture = captureRequests
            viewModel.refreshPermissions()
            if (state.settings.configured) {
                navController.navigate("capture") { launchSingleTop = true }
            } else {
                viewModel.setConfigNotice("从快捷入口触碰世界前，请先完成模型配置：填写 API URL、API Key 与模型名。")
                navController.navigate("model") { launchSingleTop = true }
            }
        }
    }

    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            HomeScreen(
                state = state,
                onOpenModel = {
                    viewModel.setConfigNotice(null)
                    navController.navigate("model")
                },
                onOpenSensors = { navController.navigate("sensors") },
                onOpenCapabilities = { navController.navigate("capabilities") },
                onOpenMemory = { navController.navigate("memory") },
                onLongPress = {
                    viewModel.refreshPermissions()
                    if (state.settings.configured) {
                        navController.navigate("capture") { launchSingleTop = true }
                    } else {
                        viewModel.setConfigNotice("模型还未配置：长按被拦截。请先填写 API URL、API Key 与模型名，再回来触碰世界。")
                        navController.navigate("model")
                    }
                },
                onResume = { viewModel.refreshPermissions() }
            )
        }

        composable("model") {
            ModelConfigScreen(
                viewModel = viewModel,
                state = state,
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() },
                onOpenDebug = { navController.navigate("debug") }
            )
        }

        composable("debug") {
            DebugScreen(
                viewModel = viewModel,
                state = state,
                onBack = { navController.popBackStack() }
            )
        }

        composable("sensors") {
            SensorsScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onRefresh = { viewModel.refreshSensors() },
                onExplain = { force -> viewModel.explainUnknownSensors(force) }
            )
        }

        composable("capabilities") {
            CapabilitiesScreen(
                viewModel = viewModel,
                state = state,
                onBack = { navController.popBackStack() }
            )
        }

        composable("memory") {
            MemoryScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onClear = { viewModel.clearMemory() }
            )
        }

        composable("capture") {
            CaptureScreen(
                settings = state.settings,
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onProceedToResult = {
                    navController.navigate("result") { launchSingleTop = true }
                }
            )
        }

        composable("result") {
            BackHandler {
                viewModel.discardSession()
                navController.popBackStack("home", inclusive = false)
            }
            ResultScreen(
                state = state.analysis,
                onRetry = { viewModel.retryAnalysis() },
                onSelect = { index -> viewModel.selectOption(index) },
                onOpenModel = {
                    viewModel.setConfigNotice(null)
                    navController.navigate("model")
                },
                onOpenDebug = { navController.navigate("debug") },
                onTouchAgain = {
                    viewModel.discardSession()
                    navController.navigate("capture") {
                        popUpTo("home") { inclusive = false }
                        launchSingleTop = true
                    }
                },
                onHome = {
                    viewModel.discardSession()
                    navController.popBackStack("home", inclusive = false)
                }
            )
        }
    }
}
