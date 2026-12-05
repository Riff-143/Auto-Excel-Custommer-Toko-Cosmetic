package com.orderlist.ai.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.orderlist.ai.AppContainer
import com.orderlist.ai.data.local.OrderEntity
import com.orderlist.ai.ui.VmFactory
import com.orderlist.ai.ui.components.AiBadge
import com.orderlist.ai.ui.components.BrandRow
import com.orderlist.ai.ui.components.EmptyState
import com.orderlist.ai.ui.components.SectionCard
import com.orderlist.ai.ui.components.StatTile
import com.orderlist.ai.ui.components.formatOrderDateTime
import com.orderlist.ai.ui.components.formatRelative
import com.orderlist.ai.ui.viewmodel.DashboardViewModel

@Composable
fun DashboardScreen(
    container: AppContainer,
    onCreateOrder: () -> Unit,
    onContinueLast: (Long) -> Unit,
    onOpenOrder: (Long) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenCatalog: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: DashboardViewModel = viewModel(factory = VmFactory.dashboard(container)),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandRow(modifier = Modifier.weight(1f))
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "Pengaturan")
                }
            }
        }

        item { HeroCard(aiConfigured = state.aiConfigured, onCreateOrder = onCreateOrder) }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(
                    label = "Total pesanan",
                    value = state.stats.totalOrders.toString(),
                    hint = "tersimpan",
                    modifier = Modifier.weight(1f),
                    icon = { Icon(Icons.Filled.Description, null, Modifier.size(14.dp)) },
                )
                StatTile(
                    label = "Total barang",
                    value = state.stats.totalQty.toString(),
                    hint = "pasang",
                    modifier = Modifier.weight(1f),
                    icon = { Icon(Icons.Filled.ShoppingBag, null, Modifier.size(14.dp)) },
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(
                    label = "Model katalog",
                    value = state.catalogModels.toString(),
                    hint = "${state.catalogColors} warna",
                    modifier = Modifier.weight(1f),
                    icon = { Icon(Icons.Filled.Inventory2, null, Modifier.size(14.dp)) },
                )
                StatTile(
                    label = "File Excel",
                    value = state.exportCount.toString(),
                    hint = "dibuat",
                    modifier = Modifier.weight(1f),
                    icon = { Icon(Icons.Filled.Insights, null, Modifier.size(14.dp)) },
                )
            }
        }

        if (state.stats.lastOrderAt != null) {
            item {
                SectionCard(
                    title = "Pesanan terakhir",
                    subtitle = formatOrderDateTime(state.stats.lastOrderAt!!),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = state.stats.lastCustomer.ifBlank { "Tanpa nama customer" },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${state.stats.lastOrderQty} pasang",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { onContinueLast(state.recent.firstOrNull()?.id ?: 0L) }) {
                            Text("Buka")
                            Icon(Icons.Filled.ChevronRight, contentDescription = null)
                        }
                    }
                }
            }
        }

        item {
            SectionCard(
                title = "Riwayat Excel",
                subtitle = if (state.recent.isEmpty()) "Belum ada pesanan" else "${state.recent.size} pesanan terbaru",
                trailing = {
                    TextButton(onClick = onOpenHistory) { Text("Semua") }
                },
            ) {
                if (state.recent.isEmpty()) {
                    EmptyState(
                        title = "Belum ada pesanan",
                        message = "Tempel daftar pesanan dari WhatsApp, lalu tekan Analisis AI.",
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        state.recent.forEach { order ->
                            RecentOrderRow(order = order, onClick = { onOpenOrder(order.id) })
                        }
                    }
                }
            }
        }

        item {
            SectionCard(title = "Status AI") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AiBadge(active = state.aiConfigured)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (state.aiConfigured) {
                            "Backend AI aktif. Hasil AI selalu diperiksa ulang oleh parser lokal."
                        } else {
                            "Backend AI belum diatur. Aplikasi tetap berjalan dengan parser lokal offline."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onOpenSettings) { Text("Atur AI") }
                    TextButton(onClick = onOpenCatalog) { Text("Kelola katalog") }
                }
            }
        }

        item {
            SectionCard(title = "Cara pakai") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TipRow("1", "Copy daftar pesanan dari WhatsApp")
                    TipRow("2", "Tempel di menu Buat Pesanan")
                    TipRow("3", "Tekan Analisis dengan AI")
                    TipRow("4", "Periksa hasil, lalu Generate Excel")
                }
            }
        }
    }
}

@Composable
private fun HeroCard(aiConfigured: Boolean, onCreateOrder: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .background(
                brush = Brush.linearGradient(listOf(colors.primary, colors.secondary)),
                shape = RoundedCornerShape(26.dp),
            )
            .padding(20.dp),
    ) {
        Column {
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.16f),
                contentColor = Color.White,
            ) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.AutoAwesome, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (aiConfigured) "AI siap membaca pesanan" else "Mode parser lokal",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Dari WhatsApp\nlangsung ke Excel",
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Tempel teks pesanan, AI mengelompokkan model, warna, ukuran dan qty.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.85f),
            )
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = onCreateOrder,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = colors.primary,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Buat Pesanan", fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.CloudOff,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Data pesanan tersimpan di HP ini",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.7f),
                )
            }
        }
    }
}

@Composable
private fun RecentOrderRow(order: OrderEntity, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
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
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${order.totalModels} model · ${order.totalQty} pasang · ${formatRelative(order.createdAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun TipRow(number: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                Text(number, style = MaterialTheme.typography.labelSmall)
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
