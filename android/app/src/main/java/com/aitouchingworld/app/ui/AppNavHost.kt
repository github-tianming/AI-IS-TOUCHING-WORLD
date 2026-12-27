package com.aitouchingworld.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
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
    // True while the navigation into "capture" came from holding the home touch key, so
    // the capture screen starts recording without asking for a second press.
    var holdCapturePending by remember { mutableStateOf(false) }
    // Whether any finger is down on the screen right now. This tracker lives on the nav
    // host root, which is already in the pointer's hit path when the finger goes down on
    // the home key, so its UP still reaches us after the screen swaps to "capture".
    val anyPointerDown = remember { mutableStateOf(false) }
    // Centre Y (window px) of the home touch key at rest; the capture page puts the very
    // same button at the very same spot so a held press stays under the finger.
    val touchKeyCenterY = remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(captureRequests) {
        if (captureRequests > lastHandledCapture) {
            lastHandledCapture = captureRequests
            holdCapturePending = false
            viewModel.refreshPermissions()
            if (state.settings.configured) {
                navController.navigate("capture") { launchSingleTop = true }
            } else {
                viewModel.setConfigNotice("从快捷入口触碰世界前，请先完成模型配置：填写 API URL、API Key 与模型名。")
                navController.navigate("model") { launchSingleTop = true }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = "home",
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pressed = event.changes.any { it.pressed }
                        if (anyPointerDown.value != pressed) anyPointerDown.value = pressed
                    }
                }
            }
    ) {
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
                        holdCapturePending = true
                        navController.navigate("capture") { launchSingleTop = true }
                    } else {
                        viewModel.setConfigNotice("模型还未配置：长按被拦截。请先填写 API URL、API Key 与模型名，再回来触碰世界。")
                        navController.navigate("model")
                    }
                },
                onResume = { viewModel.refreshPermissions() },
                onTouchKeyCenterY = { y -> touchKeyCenterY.value = y }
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
                holdFromHome = holdCapturePending,
                anyPointerDown = anyPointerDown,
                touchKeyCenterY = touchKeyCenterY,
                onBack = {
                    holdCapturePending = false
                    navController.popBackStack()
                },
                onProceedToResult = {
                    holdCapturePending = false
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
                    holdCapturePending = false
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
