package com.orderlist.ai.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.orderlist.ai.AppContainer
import com.orderlist.ai.ui.VmFactory
import com.orderlist.ai.ui.components.BrandRow
import com.orderlist.ai.ui.components.ConfirmDialog
import com.orderlist.ai.ui.components.EmptyState
import com.orderlist.ai.ui.components.SectionCard
import com.orderlist.ai.ui.viewmodel.CatalogViewModel

@Composable
fun CatalogScreen(
    container: AppContainer,
    viewModel: CatalogViewModel = viewModel(factory = VmFactory.catalog(container)),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showAddModel by remember { mutableStateOf(false) }
    var showAddColor by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { BrandRow(subtitle = "Katalog model & warna") }

        item {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                label = { Text("Cari model atau warna") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            SectionCard(
                title = "Model (${state.models.size})",
                subtitle = "Dipakai untuk menandai MODEL BARU",
                trailing = {
                    IconButton(onClick = { showAddModel = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "Tambah model")
                    }
                },
            ) {
                if (state.filteredModels.isEmpty()) {
                    EmptyState(
                        title = "Belum ada model",
                        message = "Model akan bertambah otomatis saat Anda menekan tombol katalog di halaman hasil analisis.",
                        icon = { Icon(Icons.Filled.Inventory2, contentDescription = null) },
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.filteredModels.forEach { model ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = model.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "dipakai ${model.usageCount}×",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { viewModel.deleteModel(model.id) }) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "Hapus model",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionCard(
                title = "Warna (${state.colors.size})",
                subtitle = "Dipakai untuk menandai WARNA BARU",
                trailing = {
                    IconButton(onClick = { showAddColor = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "Tambah warna")
                    }
                },
            ) {
                if (state.filteredColors.isEmpty()) {
                    EmptyState(
                        title = "Belum ada warna",
                        message = "Tambahkan warna yang biasa Anda jual, atau simpan dari hasil analisis.",
                        icon = { Icon(Icons.Filled.Palette, contentDescription = null) },
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.filteredColors.forEach { color ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(color.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "dipakai ${color.usageCount}×",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { viewModel.deleteColor(color.id) }) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "Hapus warna",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        "Katalog bukan daftar putih. Pesanan dengan model atau warna yang belum pernah ada tetap disimpan " +
                            "dan ditandai MODEL BARU / WARNA BARU sampai Anda menyetujuinya.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = { confirmClear = true }) { Text("Kosongkan katalog") }
                }
            }
        }
    }

    if (showAddModel) {
        TextInputDialog(
            title = "Tambah model",
            initial = "",
            label = "Nama model",
            onDismiss = { showAddModel = false },
            onConfirm = { name ->
                viewModel.addModel(name)
                showAddModel = false
            },
        )
    }

    if (showAddColor) {
        TextInputDialog(
            title = "Tambah warna",
            initial = "",
            label = "Nama warna",
            onDismiss = { showAddColor = false },
            onConfirm = { name ->
                viewModel.addColor(name)
                showAddColor = false
            },
        )
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "Kosongkan katalog?",
            message = "Semua model dan warna yang tersimpan akan dihapus. Pesanan yang sudah ada tidak terpengaruh.",
            confirmLabel = "Kosongkan",
            onConfirm = viewModel::clearAll,
            onDismiss = { confirmClear = false },
        )
    }
}
