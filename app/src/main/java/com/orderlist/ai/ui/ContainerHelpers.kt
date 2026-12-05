package com.orderlist.ai.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.orderlist.ai.AppContainer
import com.orderlist.ai.OrderListApplication
import com.orderlist.ai.data.repo.AppSettings
import com.orderlist.ai.ui.viewmodel.AnalyzingViewModel
import com.orderlist.ai.ui.viewmodel.CatalogViewModel
import com.orderlist.ai.ui.viewmodel.DashboardViewModel
import com.orderlist.ai.ui.viewmodel.HistoryViewModel
import com.orderlist.ai.ui.viewmodel.InputViewModel
import com.orderlist.ai.ui.viewmodel.ResultViewModel
import com.orderlist.ai.ui.viewmodel.SettingsViewModel

/** Access to the app container from any composable. */
@Composable
fun rememberContainer(): AppContainer {
    val context = LocalContext.current
    return remember(context) {
        (context.applicationContext as OrderListApplication).container
    }
}

object VmFactory {
    fun dashboard(container: AppContainer) = viewModelFactory {
        initializer { DashboardViewModel(container.orders, container.settings, container.catalog) }
    }

    fun input(container: AppContainer) = viewModelFactory {
        initializer {
            InputViewModel(container.catalog, container.settings, container.draftStore)
        }
    }

    fun analyzing(container: AppContainer) = viewModelFactory {
        initializer {
            AnalyzingViewModel(
                pipeline = container.pipeline,
                catalog = container.catalog,
                settings = container.settings,
                orders = container.orders,
                draftStore = container.draftStore,
            )
        }
    }

    fun result(container: AppContainer, orderId: Long) = viewModelFactory {
        initializer {
            ResultViewModel(
                orderId = orderId,
                orders = container.orders,
                catalog = container.catalog,
                exporter = container.exporter,
                files = container.files,
            )
        }
    }

    fun history(container: AppContainer) = viewModelFactory {
        initializer {
            HistoryViewModel(
                orders = container.orders,
                catalog = container.catalog,
                exporter = container.exporter,
                files = container.files,
                settings = container.settings,
            )
        }
    }

    fun settings(container: AppContainer) = viewModelFactory {
        initializer { SettingsViewModel(container.settings, container.aiClient, container.catalog) }
    }

    fun catalog(container: AppContainer) = viewModelFactory {
        initializer { CatalogViewModel(container.catalog) }
    }
}

val defaultSettings = AppSettings()

@Composable
fun <T : ViewModel> rememberViewModelFactory(key: Any, factory: () -> androidx.lifecycle.ViewModelProvider.Factory) =
    remember(key) { factory() }
