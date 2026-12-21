package com.aitouchingworld.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.aitouchingworld.app.ui.AppNavHost
import com.aitouchingworld.app.ui.AppViewModel
import com.aitouchingworld.app.ui.theme.AiTouchingTheme

class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels { AppViewModel.Factory(application) }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleIntent(intent)
        }
        setContent {
            AiTouchingTheme {
                AppNavHost(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == ACTION_CAPTURE) {
            viewModel.onExternalCaptureRequest()
            // Consume the action so a configuration change does not replay the capture request.
            intent.action = Intent.ACTION_MAIN
        }
    }

    companion object {
        const val ACTION_CAPTURE = "com.aitouchingworld.app.action.CAPTURE"
    }
}
