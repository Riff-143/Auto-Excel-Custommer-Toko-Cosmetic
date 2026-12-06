package com.orderlist.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.orderlist.ai.AppContainer
import com.orderlist.ai.ui.VmFactory
import com.orderlist.ai.ui.components.AiBadge
import com.orderlist.ai.ui.components.SectionCard
import com.orderlist.ai.ui.components.WarningBanner
import com.orderlist.ai.ui.viewmodel.InputViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InputScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onAnalyzeStarted: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: InputViewModel = viewModel(factory = VmFactory.input(container)),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showEmptyWarning by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Input Pesanan", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Tempel teks WhatsApp di bawah",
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
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedTextField(
                value = state.customer,
                onValueChange = viewModel::setCustomer,
                label = { Text("Nama customer (opsional)") },
                placeholder = { Text("Contoh: Helni Majalengka") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = state.text,
                onValueChange = viewModel::setText,
                label = { Text("Teks pesanan dari WhatsApp") },
                placeholder = {
                    Text(
                        "♥️SANDAL CROSS 7 CM\n✨BLUE\n36 - 37 = 1\n✨ Burgandy\n34 - 35 = 1\n...",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                textStyle = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 260.dp, max = 460.dp),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${state.lineCount} baris · ${state.charCount} karakter",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                if (state.text.isNotEmpty()) {
                    TextButton(onClick = viewModel::clear) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Hapus")
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        val clip = clipboard.getText()?.text
                        if (clip.isNullOrBlank()) {
                            scope.launch { snackbarHostState.showSnackbar("Clipboard kosong. Copy teks pesanan terlebih dahulu.") }
                        } else {
                            viewModel.appendText(clip)
                            scope.launch { snackbarHostState.showSnackbar("Teks dari clipboard ditambahkan.") }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Tempel")
                }
                OutlinedButton(
                    onClick = viewModel::loadSample,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Science, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Contoh")
                }
            }

            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AiBadge(active = state.aiEnabled && state.backendConfigured)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = when {
                                !state.aiEnabled -> "AI dimatikan"
                                !state.backendConfigured -> "Parser lokal aktif"
                                else -> "AI + parser lokal"
                            },
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = when {
                                !state.aiEnabled -> "Analisis memakai aturan lokal yang deterministik."
                                !state.backendConfigured -> "Atur backend AI agar teks yang berantakan terbaca lebih baik. Parser lokal tetap dipakai sebagai verifikasi."
                                else -> "Hasil AI selalu dicek ulang baris per baris oleh parser lokal."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = viewModel::loadFreeFormSample) {
                        Text("Contoh catatan bebas")
                    }
                    if (!state.backendConfigured) {
                        TextButton(onClick = onOpenSettings) {
                            Text("Atur AI")
                        }
                    }
                }
            }

            if (showEmptyWarning && !state.canAnalyze) {
                WarningBanner("Teks pesanan masih kosong. Tempel daftar pesanan terlebih dahulu.")
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = MaterialTheme.shapes.medium,
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("Format yang dikenali", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "♥️ = model baru · ✨ = warna · 36-37 = 1 → ukuran = qty.\n" +
                            "Format lain tetap dibaca; baris yang belum jelas disimpan untuk diperiksa.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            Button(
                onClick = {
                    if (viewModel.submit()) {
                        onAnalyzeStarted()
                    } else {
                        showEmptyWarning = true
                        scope.launch { snackbarHostState.showSnackbar("Teks pesanan masih kosong.") }
                    }
                },
                enabled = state.canAnalyze,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
            ) {
                if (state.canAnalyze) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (state.aiEnabled && state.backendConfigured) "ANALISIS DENGAN AI" else "ANALISIS PESANAN",
                        fontWeight = FontWeight.Bold,
                    )
                } else {
                    Icon(Icons.Filled.Description, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("ANALISIS DENGAN AI", fontWeight = FontWeight.Bold)
                }
            }

            Text(
                text = "Data disimpan otomatis di HP ini setelah analisis.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp),
            )
        }
    }
}
