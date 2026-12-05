package com.orderlist.ai.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.orderlist.ai.AppContainer
import com.orderlist.ai.data.local.ExportEntity
import com.orderlist.ai.data.local.OrderEntity
import com.orderlist.ai.ui.VmFactory
import com.orderlist.ai.ui.components.BrandRow
import com.orderlist.ai.ui.components.ConfirmDialog
import com.orderlist.ai.ui.components.EmptyState
import com.orderlist.ai.ui.components.StatusBadge
import com.orderlist.ai.ui.components.formatBytes
import com.orderlist.ai.ui.components.formatOrderDateTime
import com.orderlist.ai.ui.theme.statusColors
import com.orderlist.ai.ui.viewmodel.HistoryViewModel
import java.io.File

@Composable
fun HistoryScreen(
    container: AppContainer,
    onOpenOrder: (Long) -> Unit,
    onCreateOrder: () -> Unit,
    viewModel: HistoryViewModel = viewModel(factory = VmFactory.history(container)),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val message by viewModel.transientMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var pendingDelete by remember { mutableStateOf<OrderEntity?>(null) }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onCreateOrder,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Pesanan baru") },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .statusBarsPadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { BrandRow(subtitle = "Riwayat pesanan & file Excel") }

            item {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::setQuery,
                    label = { Text("Cari nama customer") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (state.orders.isEmpty() && !state.loading) {
                item {
                    EmptyState(
                        title = if (state.query.isBlank()) "Belum ada riwayat" else "Tidak ditemukan",
                        message = if (state.query.isBlank()) {
                            "Pesanan yang sudah dianalisis akan otomatis tersimpan di sini."
                        } else {
                            "Coba kata kunci lain atau periksa ejaan nama customer."
                        },
                        icon = { Icon(Icons.Filled.Description, contentDescription = null) },
                    )
                }
            }

            state.orders.forEach { order ->
                item(key = "order-${order.id}") {
                    OrderHistoryCard(
                        order = order,
                        onCreateExcel = { viewModel.regenerate(order) },
                        onOpen = { onOpenOrder(order.id) },
                        onDelete = { pendingDelete = order },
                    )
                }
            }

            if (state.exports.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Riwayat Excel",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                state.exports.take(20).forEach { export ->
                    item(key = "export-${export.id}") {
                        ExportRow(
                            export = export,
                            onShare = {
                                val file = File(export.filePath)
                                if (file.exists()) {
                                    val uri = container.files.shareUri(file)
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Bagikan Excel"))
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { order ->
        ConfirmDialog(
            title = "Hapus pesanan?",
            message = "Pesanan ${order.customerName.ifBlank { "tanpa nama" }} (${order.totalQty} pasang) akan dihapus dari HP.",
            onConfirm = { viewModel.delete(order.id) },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun OrderHistoryCard(
    order: OrderEntity,
    onCreateExcel: () -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val status = statusColors()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = order.customerName.take(1).uppercase().ifBlank { "?" },
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = order.customerName.ifBlank { "Tanpa nama customer" },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = formatOrderDateTime(order.createdAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Aksi")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Buka & edit") },
                            onClick = { menuOpen = false; onOpen() },
                        )
                        DropdownMenuItem(
                            text = { Text("Generate ulang Excel") },
                            leadingIcon = { Icon(Icons.Filled.Refresh, null) },
                            onClick = { menuOpen = false; onCreateExcel() },
                        )
                        DropdownMenuItem(
                            text = { Text("Hapus") },
                            leadingIcon = { Icon(Icons.Filled.Delete, null) },
                            onClick = { menuOpen = false; onDelete() },
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(
                    text = "${order.totalQty} pasang",
                    container = status.validContainer,
                    content = status.valid,
                )
                StatusBadge(
                    text = "${order.totalModels} model",
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    content = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                StatusBadge(
                    text = "${order.totalSizes} baris",
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    content = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (order.needsReview > 0) {
                    StatusBadge(
                        text = "${order.needsReview} periksa",
                        container = status.warningContainer,
                        content = status.warning,
                    )
                }
            }
            if (order.engine.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = order.engine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ExportRow(export: ExportEntity, onShare: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = export.fileName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${formatOrderDateTime(export.createdAt)} · ${export.totalQty} pasang · ${formatBytes(export.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onShare) {
                Icon(Icons.Filled.Share, contentDescription = "Bagikan")
            }
        }
    }
}
