package com.evertrail.mindy

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import com.evertrail.mindy.core.designsystem.MindyTheme
import com.evertrail.mindy.core.designsystem.MindyThemeMode
import com.evertrail.mindy.ui.MindyRootScreen
import com.evertrail.mindy.ui.MindyViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.parseColor("#0B0D14")),
            navigationBarStyle = SystemBarStyle.dark(Color.parseColor("#0B0D14")),
        )
        setContent {
            val viewModel: MindyViewModel = hiltViewModel()
            val themeMode by viewModel.themeMode.collectAsState()
            val useDark = when (themeMode) {
                MindyThemeMode.DARK -> true
                MindyThemeMode.LIGHT -> false
                MindyThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            LaunchedEffect(useDark) {
                val barStyle = if (useDark) {
                    SystemBarStyle.dark(Color.parseColor("#0B0D14"))
                } else {
                    SystemBarStyle.light(Color.parseColor("#F8FAFC"), Color.parseColor("#F8FAFC"))
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }
            MindyTheme(themeMode = themeMode) {
                MindyRootScreen(viewModel = viewModel)
            }
        }
    }
}
