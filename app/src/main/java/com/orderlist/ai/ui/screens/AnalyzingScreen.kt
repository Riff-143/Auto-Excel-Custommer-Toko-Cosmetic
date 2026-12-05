package com.orderlist.ai.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.orderlist.ai.AppContainer
import com.orderlist.ai.ui.VmFactory
import com.orderlist.ai.ui.components.OrderListLogo
import com.orderlist.ai.ui.components.WarningBanner
import com.orderlist.ai.ui.theme.statusColors
import com.orderlist.ai.ui.viewmodel.AnalyzingViewModel
import com.orderlist.ai.ui.viewmodel.StageStatus

@Composable
fun AnalyzingScreen(
    container: AppContainer,
    onFinished: (Long) -> Unit,
    onBack: () -> Unit,
    viewModel: AnalyzingViewModel = viewModel(factory = VmFactory.analyzing(container)),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val status = statusColors()
    val doneCount = state.stages.count { it.status == StageStatus.DONE }
    val progress = doneCount.toFloat() / state.stages.size

    LaunchedEffect(state.orderId) {
        state.orderId?.let { onFinished(it) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        OrderListLogo(size = 64)
        Spacer(Modifier.height(18.dp))
        Text(
            text = if (state.running) "Membaca pesanan…" else if (state.orderId != null) "Selesai" else "Gagal menganalisis",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        if (state.customer.isNotBlank()) {
            Text(
                text = "Customer: ${state.customer}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(22.dp))

        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
        )
        Spacer(Modifier.height(22.dp))

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                state.stages.forEach { stageUi ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        when (stageUi.status) {
                            StageStatus.DONE -> Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = status.valid,
                                modifier = Modifier.size(20.dp),
                            )
                            StageStatus.ACTIVE -> CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            StageStatus.SKIPPED -> Icon(
                                Icons.Filled.Close,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(18.dp),
                            )
                            StageStatus.PENDING -> Icon(
                                Icons.Filled.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stageUi.stage.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (stageUi.status == StageStatus.PENDING) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                            if (stageUi.detail.isNotBlank()) {
                                Text(
                                    text = stageUi.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = state.error != null && state.orderId == null) {
            Column {
                Spacer(Modifier.height(16.dp))
                WarningBanner(
                    text = state.error ?: "",
                    tone = com.orderlist.ai.ui.components.BannerTone.ERROR,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onBack) { Text("Kembali") }
                    Button(onClick = viewModel::start) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Coba lagi")
                    }
                }
            }
        }

        if (state.orderId != null) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = state.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Button(onClick = { state.orderId?.let(onFinished) }) { Text("Lihat hasil") }
            }
        }
    }
}
