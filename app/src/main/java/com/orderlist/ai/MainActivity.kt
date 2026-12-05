package com.orderlist.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orderlist.ai.data.repo.AppSettings
import com.orderlist.ai.ui.navigation.OrderListApp
import com.orderlist.ai.ui.theme.OrderListTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as OrderListApplication).container
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(
                initialValue = AppSettings(),
            )
            OrderListTheme(themeMode = settings.themeMode) {
                OrderListApp(container = container)
            }
        }
    }
}
