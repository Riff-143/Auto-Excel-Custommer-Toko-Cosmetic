package com.orderlist.ai.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.orderlist.ai.AppContainer
import com.orderlist.ai.ui.screens.AnalyzingScreen
import com.orderlist.ai.ui.screens.CatalogScreen
import com.orderlist.ai.ui.screens.DashboardScreen
import com.orderlist.ai.ui.screens.HistoryScreen
import com.orderlist.ai.ui.screens.InputScreen
import com.orderlist.ai.ui.screens.ResultScreen
import com.orderlist.ai.ui.screens.SettingsScreen

object Routes {
    const val DASHBOARD = "dashboard"
    const val INPUT = "input"
    const val ANALYZING = "analyzing"
    const val RESULT = "result/{orderId}"
    const val HISTORY = "history"
    const val CATALOG = "catalog"
    const val SETTINGS = "settings"

    fun result(orderId: Long) = "result/$orderId"
}

private data class TopDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val icon: ImageVector,
)

private val topDestinations = listOf(
    TopDestination(Routes.DASHBOARD, "Beranda", Icons.Filled.Home, Icons.Outlined.Home),
    TopDestination(Routes.HISTORY, "Riwayat", Icons.Filled.History, Icons.Outlined.History),
    TopDestination(Routes.CATALOG, "Katalog", Icons.Filled.Inventory2, Icons.Outlined.Inventory2),
    TopDestination(Routes.SETTINGS, "Pengaturan", Icons.Filled.Settings, Icons.Outlined.Settings),
)

@Composable
fun OrderListApp(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    fun navigateTop(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        // Each destination handles its own status bar inset (TopAppBar or statusBarsPadding).
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (currentRoute in topDestinations.map { it.route }) {
                NavigationBar {
                    topDestinations.forEach { destination ->
                        val selected = currentRoute == destination.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { if (!selected) navigateTop(destination.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) destination.selectedIcon else destination.icon,
                                    contentDescription = destination.label,
                                )
                            },
                            label = { Text(destination.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            NavHost(
                navController = navController,
                startDestination = Routes.DASHBOARD,
            ) {
                composable(Routes.DASHBOARD) {
                    DashboardScreen(
                        container = container,
                        onCreateOrder = { navController.navigate(Routes.INPUT) },
                        onContinueLast = { orderId -> navController.navigate(Routes.result(orderId)) },
                        onOpenOrder = { orderId -> navController.navigate(Routes.result(orderId)) },
                        onOpenHistory = { navigateTop(Routes.HISTORY) },
                        onOpenCatalog = { navigateTop(Routes.CATALOG) },
                        onOpenSettings = { navigateTop(Routes.SETTINGS) },
                    )
                }
                composable(Routes.INPUT) {
                    InputScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onAnalyzeStarted = {
                            navController.navigate(Routes.ANALYZING) {
                                popUpTo(Routes.INPUT) { inclusive = true }
                            }
                        },
                        onOpenSettings = { navigateTop(Routes.SETTINGS) },
                    )
                }
                composable(Routes.ANALYZING) {
                    AnalyzingScreen(
                        container = container,
                        onFinished = { orderId ->
                            navController.navigate(Routes.result(orderId)) {
                                popUpTo(Routes.ANALYZING) { inclusive = true }
                            }
                        },
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(
                    route = Routes.RESULT,
                    arguments = listOf(navArgument("orderId") { type = NavType.LongType }),
                ) { entry ->
                    val orderId = entry.arguments?.getLong("orderId") ?: 0L
                    ResultScreen(
                        container = container,
                        orderId = orderId,
                        onBack = { navController.popBackStack() },
                        onDeleted = {
                            navController.navigate(Routes.DASHBOARD) {
                                popUpTo(Routes.DASHBOARD) { inclusive = true }
                            }
                        },
                    )
                }
                composable(Routes.HISTORY) {
                    HistoryScreen(
                        container = container,
                        onOpenOrder = { orderId -> navController.navigate(Routes.result(orderId)) },
                        onCreateOrder = { navController.navigate(Routes.INPUT) },
                    )
                }
                composable(Routes.CATALOG) {
                    CatalogScreen(container = container)
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen(container = container)
                }
            }
        }
    }
}
