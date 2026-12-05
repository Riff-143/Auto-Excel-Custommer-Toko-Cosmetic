package com.orderlist.ai.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.orderlist.ai.AppContainer
import com.orderlist.ai.domain.model.ColorGroup
import com.orderlist.ai.domain.model.ItemFlag
import com.orderlist.ai.domain.model.ModelGroup
import com.orderlist.ai.domain.model.OrderAnalysis
import com.orderlist.ai.domain.model.OrderItem
import com.orderlist.ai.domain.model.PendingLine
import com.orderlist.ai.ui.VmFactory
import com.orderlist.ai.ui.components.BannerTone
import com.orderlist.ai.ui.components.ConfirmDialog
import com.orderlist.ai.ui.components.EmptyState
import com.orderlist.ai.ui.components.FlagBadge
import com.orderlist.ai.ui.components.SectionCard
import com.orderlist.ai.ui.components.StatusBadge
import com.orderlist.ai.ui.components.WarningBanner
import com.orderlist.ai.ui.components.formatBytes
import com.orderlist.ai.ui.components.formatOrderDateTime
import com.orderlist.ai.ui.theme.statusColors
import com.orderlist.ai.ui.viewmodel.ItemDraft
import com.orderlist.ai.ui.viewmodel.ResultViewModel
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultScreen(
    container: AppContainer,
    orderId: Long,
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    viewModel: ResultViewModel = viewModel(factory = VmFactory.result(container, orderId)),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val analysis = state.analysis
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val status = statusColors()

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var renameModelIndex by remember { mutableStateOf<Int?>(null) }
    var renameColorTarget by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var addColorTarget by remember { mutableStateOf<Int?>(null) }
    var addModelDialog by remember { mutableStateOf(false) }
    var moveTarget by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    if (state.loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (state.notFound || analysis == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(
                title = "Pesanan tidak ditemukan",
                message = "Data mungkin sudah dihapus.",
                action = { OutlinedButton(onClick = onBack) { Text("Kembali") } },
            )
        }
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Hasil Analisis", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "${analysis.engineName} · ${if (state.saving) "menyimpan…" else "tersimpan"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::saveCatalog) {
                        Icon(Icons.Filled.BookmarkAdd, contentDescription = "Simpan model & warna ke katalog")
                    }
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Hapus pesanan")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${analysis.totalQty} pasang",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "${analysis.models.size} model · ${analysis.totalColors} warna · ${analysis.totalSizes} baris",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = viewModel::generateExcel,
                            enabled = !state.exporting && analysis.models.isNotEmpty(),
                            modifier = Modifier.height(48.dp),
                        ) {
                            if (state.exporting) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Membuat…")
                            } else {
                                Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("GENERATE EXCEL", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (analysis.needsReviewCount > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "⚠ ${analysis.needsReviewCount} data perlu diperiksa sebelum dikirim.",
                            style = MaterialTheme.typography.bodySmall,
                            color = status.warning,
                        )
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 18.dp, end = 18.dp, top = 8.dp, bottom = 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { CustomerHeader(analysis, onEditName = { renameModelIndex = null }, onRename = viewModel::setCustomerName) }

            analysis.totalsWarning?.let { warning ->
                item { WarningBanner(warning) }
            }

            analysis.warnings.take(4).forEach { warning ->
                item { WarningBanner(warning, tone = BannerTone.INFO) }
            }

            analysis.models.forEachIndexed { modelIndex, model ->
                item(key = "model-$modelIndex-${model.name}") {
                    ModelCard(
                        model = model,
                        modelIndex = modelIndex,
                        onRenameModel = { renameModelIndex = modelIndex },
                        onDeleteModel = {
                            showDeleteConfirm = false
                            viewModel.deleteModel(modelIndex)
                        },
                        onAddColor = { addColorTarget = modelIndex },
                        onRenameColor = { colorIndex -> renameColorTarget = modelIndex to colorIndex },
                        onDeleteColor = { colorIndex -> viewModel.deleteColor(modelIndex, colorIndex) },
                        onAddItem = { colorIndex ->
                            viewModel.openItemEditor(ItemDraft(modelIndex, colorIndex))
                        },
                        onEditItem = { colorIndex, itemIndex ->
                            val item = model.colors[colorIndex].items[itemIndex]
                            viewModel.openItemEditor(
                                ItemDraft(
                                    modelIndex = modelIndex,
                                    colorIndex = colorIndex,
                                    itemIndex = itemIndex,
                                    size = item.size,
                                    qty = item.qty?.toString().orEmpty(),
                                    note = item.note,
                                ),
                            )
                        },
                        onDeleteItem = { colorIndex, itemIndex -> viewModel.deleteItem(modelIndex, colorIndex, itemIndex) },
                        onMoveItem = { colorIndex, itemIndex -> moveTarget = Triple(modelIndex, colorIndex, itemIndex) },
                    )
                }
            }

            item {
                OutlinedButton(
                    onClick = { addModelDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Tambah model")
                }
            }

            if (analysis.activePending.isNotEmpty()) {
                item {
                    SectionCard(
                        title = "Data perlu diperiksa (${analysis.activePending.size})",
                        subtitle = "Baris asli dari WhatsApp yang belum sepenuhnya dipahami",
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            analysis.activePending.forEach { pending ->
                                PendingRow(
                                    pending = pending,
                                    onFix = { viewModel.openPendingEditor(pending) },
                                    onDismiss = { viewModel.dismissPending(pending.id) },
                                )
                            }
                        }
                    }
                }
            }

            if (state.exports.isNotEmpty()) {
                item {
                    SectionCard(title = "File Excel tersimpan", subtitle = "${state.exports.size} file") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.exports.forEach { export ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            export.fileName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "${formatOrderDateTime(export.createdAt)} · ${formatBytes(export.sizeBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = {
                                        shareFile(context, File(export.filePath), container)
                                    }) {
                                        Icon(Icons.Filled.Share, contentDescription = "Bagikan")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------- dialogs

    state.itemDraft?.let { draft ->
        ItemEditorDialog(
            draft = draft,
            onDismiss = viewModel::closeItemEditor,
            onSave = viewModel::submitItem,
        )
    }

    state.pendingEditor?.let { pending ->
        PendingFixDialog(
            pending = pending,
            analysis = analysis,
            onDismiss = viewModel::closePendingEditor,
            onSave = { modelIndex, colorIndex, size, qty, note ->
                viewModel.resolvePending(pending, modelIndex, colorIndex, size, qty, note)
            },
        )
    }

    state.exportedFile?.let { exported ->
        AlertDialog(
            onDismissRequest = viewModel::consumeExportedFile,
            title = { Text("Excel berhasil dibuat") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(exported.fileName, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Total ${analysis.totalQty} pasang · ${analysis.models.size} model",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Format A4 siap cetak. Dapat dibuka di Microsoft Excel dan Google Sheets.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    shareFile(context, exported.file, container, exported.uri.toString())
                    viewModel.consumeExportedFile()
                }) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Bagikan")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        viewModel.saveLastExportToDownloads()
                        viewModel.consumeExportedFile()
                    }) { Text("Simpan") }
                    TextButton(onClick = viewModel::consumeExportedFile) { Text("Tutup") }
                }
            },
        )
    }

    if (showDeleteConfirm) {
        ConfirmDialog(
            title = "Hapus pesanan ini?",
            message = "Pesanan dan riwayat Excel-nya akan dihapus dari HP. Tindakan ini tidak bisa dibatalkan.",
            onConfirm = { viewModel.deleteOrder(onDeleted) },
            onDismiss = { showDeleteConfirm = false },
        )
    }

    renameModelIndex?.let { index ->
        TextInputDialog(
            title = "Ubah nama model",
            initial = analysis.models.getOrNull(index)?.name.orEmpty(),
            label = "Nama model",
            onDismiss = { renameModelIndex = null },
            onConfirm = { name ->
                viewModel.renameModel(index, name)
                renameModelIndex = null
            },
        )
    }

    renameColorTarget?.let { (modelIndex, colorIndex) ->
        TextInputDialog(
            title = "Ubah nama warna",
            initial = analysis.models.getOrNull(modelIndex)?.colors?.getOrNull(colorIndex)?.name.orEmpty(),
            label = "Nama warna",
            onDismiss = { renameColorTarget = null },
            onConfirm = { name ->
                viewModel.renameColor(modelIndex, colorIndex, name)
                renameColorTarget = null
            },
        )
    }

    addColorTarget?.let { modelIndex ->
        TextInputDialog(
            title = "Tambah warna",
            initial = "",
            label = "Nama warna",
            onDismiss = { addColorTarget = null },
            onConfirm = { name ->
                viewModel.addColor(modelIndex, name)
                addColorTarget = null
            },
        )
    }

    if (addModelDialog) {
        TextInputDialog(
            title = "Tambah model",
            initial = "",
            label = "Nama model",
            onDismiss = { addModelDialog = false },
            onConfirm = { name ->
                viewModel.addModel(name)
                addModelDialog = false
            },
        )
    }

    moveTarget?.let { (modelIndex, colorIndex, itemIndex) ->
        MoveItemDialog(
            analysis = analysis,
            sourceModel = modelIndex,
            sourceColor = colorIndex,
            itemIndex = itemIndex,
            onDismiss = { moveTarget = null },
            onMove = { targetModel, targetColor ->
                viewModel.moveItem(modelIndex, colorIndex, itemIndex, targetModel, targetColor)
                moveTarget = null
            },
        )
    }
}

private fun shareFile(
    context: android.content.Context,
    file: File,
    container: AppContainer,
    uriString: String? = null,
) {
    val uri = uriString?.let { android.net.Uri.parse(it) } ?: container.files.shareUri(file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, file.name)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Bagikan file Excel"))
}

@Composable
private fun CustomerHeader(analysis: OrderAnalysis, onEditName: () -> Unit, onRename: (String) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    val status = statusColors()

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = analysis.customerName.ifBlank { "Tanpa nama customer" },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = formatOrderDateTime(analysis.createdAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { editing = true }) {
                Icon(Icons.Filled.Edit, contentDescription = "Ubah nama customer", modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusBadge(
                text = "${analysis.models.size} model",
                container = MaterialTheme.colorScheme.secondaryContainer,
                content = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            StatusBadge(
                text = "${analysis.totalQty} pasang",
                container = status.validContainer,
                content = status.valid,
            )
            val validRows = analysis.models.sumOf { model ->
                model.colors.sumOf { color -> color.items.count { !it.needsReview && (it.qty ?: 0) > 0 } }
            }
            StatusBadge(
                text = "$validRows valid",
                container = status.validContainer,
                content = status.valid,
            )
            if (analysis.needsReviewCount > 0) {
                StatusBadge(
                    text = "${analysis.needsReviewCount} perlu diperiksa",
                    container = status.warningContainer,
                    content = status.warning,
                )
            }
        }
    }

    if (editing) {
        TextInputDialog(
            title = "Nama customer",
            initial = analysis.customerName,
            label = "Nama customer",
            onDismiss = { editing = false },
            onConfirm = { name ->
                onRename(name)
                editing = false
            },
        )
    }
}

@Composable
private fun ModelCard(
    model: ModelGroup,
    modelIndex: Int,
    onRenameModel: () -> Unit,
    onDeleteModel: () -> Unit,
    onAddColor: () -> Unit,
    onRenameColor: (Int) -> Unit,
    onDeleteColor: (Int) -> Unit,
    onAddItem: (Int) -> Unit,
    onEditItem: (Int, Int) -> Unit,
    onDeleteItem: (Int, Int) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val status = statusColors()

    SectionCard(
        title = model.name,
        subtitle = "${model.colors.size} warna · ${model.totalQty} pasang",
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (model.isNewModel) {
                    StatusBadge(
                        text = "MODEL BARU",
                        container = status.newModelContainer,
                        content = status.newModel,
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Menu model")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Ubah nama model") },
                            onClick = { menuOpen = false; onRenameModel() },
                        )
                        DropdownMenuItem(
                            text = { Text("Tambah warna") },
                            onClick = { menuOpen = false; onAddColor() },
                        )
                        DropdownMenuItem(
                            text = { Text("Hapus model") },
                            onClick = { menuOpen = false; onDeleteModel() },
                        )
                    }
                }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            model.colors.forEachIndexed { colorIndex, color ->
                ColorBlock(
                    color = color,
                    onRename = { onRenameColor(colorIndex) },
                    onDelete = { onDeleteColor(colorIndex) },
                    onAddItem = { onAddItem(colorIndex) },
                    onEditItem = { itemIndex -> onEditItem(colorIndex, itemIndex) },
                    onDeleteItem = { itemIndex -> onDeleteItem(colorIndex, itemIndex) },
                    onMoveItem = { itemIndex -> onMoveItem(colorIndex, itemIndex) },
                )
            }
            TextButton(onClick = onAddColor) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Tambah warna")
            }
        }
    }
}

@Composable
private fun ColorBlock(
    color: ColorGroup,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onAddItem: () -> Unit,
    onEditItem: (Int) -> Unit,
    onDeleteItem: (Int) -> Unit,
    onMoveItem: (Int) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val status = statusColors()

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = color.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (color.isNewColor) {
                    StatusBadge(
                        text = "WARNA BARU",
                        container = status.infoContainer,
                        content = status.info,
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = "${color.totalQty} pasang",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Menu warna", modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Ubah nama warna") },
                            onClick = { menuOpen = false; onRename() },
                        )
                        DropdownMenuItem(
                            text = { Text("Hapus warna") },
                            onClick = { menuOpen = false; onDelete() },
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            color.items.forEachIndexed { itemIndex, item ->
                ItemRow(
                    number = itemIndex + 1,
                    item = item,
                    onEdit = { onEditItem(itemIndex) },
                    onDelete = { onDeleteItem(itemIndex) },
                    onMove = { onMoveItem(itemIndex) },
                )
            }
            if (color.items.isEmpty()) {
                Text(
                    "Belum ada ukuran.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onAddItem, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Ukuran", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun ItemRow(
    number: Int,
    item: OrderItem,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMove: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = number.toString().padStart(2, '0'),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(22.dp),
            )
            Text(
                text = item.size.ifBlank { "?" },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                textDecoration = if (item.size.isBlank()) TextDecoration.LineThrough else null,
                modifier = Modifier.width(76.dp),
            )
            Text(
                text = item.qty?.toString() ?: "?",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = if (item.qty == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(34.dp),
            )
            Column(Modifier.weight(1f)) {
                if (item.note.isNotBlank()) {
                    Text(
                        text = item.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    item.badges.take(2).forEach { flag ->
                        if (flag != ItemFlag.NEW_MODEL && flag != ItemFlag.NEW_COLOR) {
                            FlagBadge(flag)
                        }
                    }
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Aksi", modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Edit") },
                        leadingIcon = { Icon(Icons.Filled.Edit, null) },
                        onClick = { menuOpen = false; onEdit() },
                    )
                    DropdownMenuItem(
                        text = { Text("Pindah model/warna") },
                        leadingIcon = { Icon(Icons.Filled.SwapHoriz, null) },
                        onClick = { menuOpen = false; onMove() },
                    )
                    DropdownMenuItem(
                        text = { Text("Hapus") },
                        leadingIcon = { Icon(Icons.Filled.Delete, null) },
                        onClick = { menuOpen = false; onDelete() },
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }
}

@Composable
private fun PendingRow(pending: PendingLine, onFix: () -> Unit, onDismiss: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = statusColors().warningContainer.copy(alpha = 0.7f),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = statusColors().warning,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = pending.reason,
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColors().warning,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(pending.originalText, style = MaterialTheme.typography.bodyMedium)
            pending.contextModel?.let { model ->
                Text(
                    text = "Konteks: $model${pending.contextColor?.let { " · $it" } ?: ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row {
                TextButton(onClick = onFix) { Text("Perbaiki") }
                TextButton(onClick = onDismiss) { Text("Abaikan") }
            }
        }
    }
}

@Composable
private fun ItemEditorDialog(draft: ItemDraft, onDismiss: () -> Unit, onSave: (ItemDraft) -> Unit) {
    var size by remember(draft) { mutableStateOf(draft.size) }
    var qty by remember(draft) { mutableStateOf(draft.qty) }
    var note by remember(draft) { mutableStateOf(draft.note) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (draft.itemIndex == null) "Tambah ukuran" else "Edit ukuran") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = size,
                    onValueChange = { size = it },
                    label = { Text("Ukuran (contoh 36-37)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = qty,
                    onValueChange = { input -> qty = input.filter { it.isDigit() }.take(4) },
                    label = { Text("Qty") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Keterangan (opsional)") },
                )
                if (qty.isBlank() || size.isBlank()) {
                    Text(
                        "Kosongkan hanya bila memang belum diketahui — aplikasi tidak akan mengarang angka.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(draft.copy(size = size, qty = qty, note = note)) }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

@Composable
private fun PendingFixDialog(
    pending: PendingLine,
    analysis: OrderAnalysis,
    onDismiss: () -> Unit,
    onSave: (Int, Int, String, Int?, String) -> Unit,
) {
    var modelIndex by remember(pending) { mutableStateOf(0) }
    var colorIndex by remember(pending) { mutableStateOf(0) }
    var size by remember(pending) { mutableStateOf(pending.suggestedSize.orEmpty()) }
    var qty by remember(pending) { mutableStateOf(pending.suggestedQty?.toString().orEmpty()) }
    var note by remember(pending) { mutableStateOf("") }
    var modelMenu by remember { mutableStateOf(false) }
    var colorMenu by remember { mutableStateOf(false) }

    val model = analysis.models.getOrNull(modelIndex)
    val color = model?.colors?.getOrNull(colorIndex)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Perbaiki baris") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(pending.originalText, style = MaterialTheme.typography.bodyMedium)
                if (analysis.models.isEmpty()) {
                    Text(
                        "Belum ada model. Tambahkan model terlebih dahulu.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Box {
                    OutlinedButton(
                        onClick = { modelMenu = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = analysis.models.isNotEmpty(),
                    ) {
                        Text(model?.name ?: "Pilih model", modifier = Modifier.weight(1f))
                    }
                    DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                        analysis.models.forEachIndexed { index, item ->
                            DropdownMenuItem(
                                text = { Text(item.name) },
                                onClick = {
                                    modelIndex = index
                                    colorIndex = 0
                                    modelMenu = false
                                },
                            )
                        }
                    }
                }
                Box {
                    OutlinedButton(
                        onClick = { colorMenu = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = (model?.colors?.size ?: 0) > 0,
                    ) {
                        Text(color?.name ?: "Pilih warna", modifier = Modifier.weight(1f))
                    }
                    DropdownMenu(expanded = colorMenu, onDismissRequest = { colorMenu = false }) {
                        model?.colors?.forEachIndexed { index, item ->
                            DropdownMenuItem(
                                text = { Text(item.name) },
                                onClick = {
                                    colorIndex = index
                                    colorMenu = false
                                },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = size,
                    onValueChange = { size = it },
                    label = { Text("Ukuran") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = qty,
                    onValueChange = { input -> qty = input.filter { it.isDigit() }.take(4) },
                    label = { Text("Qty") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Catatan (opsional)") },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(modelIndex, colorIndex, size, qty.toIntOrNull(), note) },
                enabled = analysis.models.isNotEmpty(),
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

@Composable
private fun MoveItemDialog(
    analysis: OrderAnalysis,
    sourceModel: Int,
    sourceColor: Int,
    itemIndex: Int,
    onDismiss: () -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    var modelIndex by remember(sourceModel, sourceColor, itemIndex) { mutableStateOf(sourceModel) }
    var colorIndex by remember(sourceModel, sourceColor, itemIndex) { mutableStateOf(sourceColor) }
    var modelMenu by remember { mutableStateOf(false) }
    var colorMenu by remember { mutableStateOf(false) }
    val model = analysis.models.getOrNull(modelIndex)
    val item = analysis.models.getOrNull(sourceModel)?.colors?.getOrNull(sourceColor)?.items?.getOrNull(itemIndex)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pindahkan ${item?.size ?: "ukuran"}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box {
                    OutlinedButton(onClick = { modelMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(model?.name ?: "Model tujuan", modifier = Modifier.weight(1f))
                    }
                    DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                        analysis.models.forEachIndexed { index, item ->
                            DropdownMenuItem(
                                text = { Text(item.name) },
                                onClick = { modelIndex = index; colorIndex = 0; modelMenu = false },
                            )
                        }
                    }
                }
                Box {
                    OutlinedButton(onClick = { colorMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            model?.colors?.getOrNull(colorIndex)?.name ?: "Warna tujuan",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    DropdownMenu(expanded = colorMenu, onDismissRequest = { colorMenu = false }) {
                        model?.colors?.forEachIndexed { index, color ->
                            DropdownMenuItem(
                                text = { Text(color.name) },
                                onClick = { colorIndex = index; colorMenu = false },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onMove(modelIndex, colorIndex) }) { Text("Pindahkan") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

@Composable
fun TextInputDialog(
    title: String,
    initial: String,
    label: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(value) }, enabled = value.isNotBlank()) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}
