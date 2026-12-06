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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.orderlist.ai.AppContainer
import com.orderlist.ai.data.remote.AiConfig
import com.orderlist.ai.data.remote.AiMode
import com.orderlist.ai.data.repo.ThemeMode
import com.orderlist.ai.ui.VmFactory
import com.orderlist.ai.ui.components.BannerTone
import com.orderlist.ai.ui.components.BrandRow
import com.orderlist.ai.ui.components.SectionCard
import com.orderlist.ai.ui.components.WarningBanner
import com.orderlist.ai.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    container: AppContainer,
    viewModel: SettingsViewModel = viewModel(factory = VmFactory.settings(container)),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var mode by rememberSaveable { mutableStateOf(state.settings.aiMode) }
    var url by rememberSaveable(state.settings.backendUrl) { mutableStateOf(state.settings.backendUrl) }
    var token by rememberSaveable(state.settings.appToken) { mutableStateOf(state.settings.appToken) }
    var key by rememberSaveable(state.settings.geminiKey) { mutableStateOf(state.settings.geminiKey) }
    var model by rememberSaveable(state.settings.geminiModel) { mutableStateOf(state.settings.geminiModel) }
    var showKey by rememberSaveable { mutableStateOf(false) }

    // Keep the chip selection in sync once the stored settings finish loading.
    LaunchedEffect(state.settings.aiMode) {
        if (state.settings.aiMode != mode) mode = state.settings.aiMode
    }

    fun save(thenTest: Boolean = false) {
        viewModel.saveConnection(
            mode = mode,
            backendUrl = url,
            appToken = token,
            geminiKey = key,
            geminiModel = model,
            thenTest = thenTest,
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            BrandRow(subtitle = "Pengaturan aplikasi")

            SectionCard(
                title = "Sumber AI",
                subtitle = if (state.settings.geminiKey.isNotBlank()) {
                    "Kunci tersimpan: ${state.settings.aiConfig.maskedKey}"
                } else {
                    "Pilih bagaimana aplikasi membaca pesanan dengan AI"
                },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiMode.entries.forEach { option ->
                        FilterChip(
                            selected = mode == option,
                            onClick = {
                                mode = option
                                viewModel.updateMode(option)
                            },
                            label = { Text(option.label) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = mode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (mode == AiMode.GEMINI_DIRECT) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it.trim() },
                        label = { Text("API key Gemini") },
                        placeholder = { Text("AIza… atau AQ.…") },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            Row {
                                IconButton(onClick = { showKey = !showKey }) {
                                    Icon(
                                        imageVector = if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = if (showKey) "Sembunyikan kunci" else "Lihat kunci",
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                        if (pasted.isBlank()) {
                                            scope.launch { snackbarHostState.showSnackbar("Clipboard kosong.") }
                                        } else {
                                            key = pasted
                                            scope.launch { snackbarHostState.showSnackbar("API key ditempel dari clipboard.") }
                                        }
                                    },
                                ) {
                                    Icon(Icons.Filled.ContentPaste, contentDescription = "Tempel dari clipboard")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it.trim() },
                        label = { Text("Model Gemini") },
                        placeholder = { Text(AiConfig.DEFAULT_GEMINI_MODEL) },
                        singleLine = true,
                        supportingText = { Text("Kosongkan untuk ${AiConfig.DEFAULT_GEMINI_MODEL}") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { save() }) { Text("Simpan kunci") }
                        OutlinedButton(onClick = { save(thenTest = true) }, enabled = !state.testing) {
                            if (state.testing) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("Tes kunci")
                        }
                        if (key.isNotBlank() || state.settings.geminiKey.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    key = ""
                                    save()
                                    scope.launch { snackbarHostState.showSnackbar("API key dihapus dari perangkat.") }
                                },
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Hapus")
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    WarningBanner(
                        text = "Mode API key langsung menyimpan kunci di HP ini (penyimpanan privat aplikasi, " +
                            "tidak ikut backup cloud dan tidak ditulis ke Excel). Siapa pun yang memegang HP atau " +
                            "membaca data aplikasi bisa memakai kuota kunci tersebut. Untuk pemakaian toko sehari-hari " +
                            "dan banyak HP, pakai mode Backend.",
                        tone = BannerTone.WARNING,
                    )
                } else {
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it.trim() },
                        label = { Text("URL backend") },
                        placeholder = { Text("https://orderlist-ai.onrender.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it.trim() },
                        label = { Text("Token aplikasi (opsional)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { save() }) { Text("Simpan") }
                        OutlinedButton(onClick = { save(thenTest = true) }, enabled = !state.testing) {
                            if (state.testing) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("Tes koneksi")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Mode backend tidak menyimpan API key apa pun di HP. Kunci Gemini/OpenAI hanya " +
                                "ada di environment server; token aplikasi mencegah orang lain memakai backend Anda.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Gunakan AI", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Jika mati, analisis memakai parser lokal saja.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.settings.useAi,
                        onCheckedChange = viewModel::updateUseAi,
                    )
                }

                state.testResult?.let { result ->
                    Spacer(Modifier.height(10.dp))
                    WarningBanner(
                        text = result,
                        tone = if (result.startsWith("Terhubung")) BannerTone.INFO else BannerTone.ERROR,
                    )
                }
            }

            SectionCard(title = "Pesanan") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Simpan model & warna baru otomatis", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Model/warna baru langsung masuk katalog setelah analisis.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.settings.autoSaveCatalog,
                        onCheckedChange = viewModel::updateAutoCatalog,
                    )
                }
            }

            SectionCard(title = "Tampilan") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { themeMode ->
                        FilterChip(
                            selected = state.settings.themeMode == themeMode,
                            onClick = { viewModel.updateTheme(themeMode) },
                            label = { Text(themeMode.label) },
                        )
                    }
                }
            }

            SectionCard(
                title = "Katalog model & warna",
                subtitle = "${state.catalogModels} model · ${state.catalogColors} warna tersimpan",
            ) {
                Text(
                    "Katalog dipakai untuk menandai MODEL BARU dan WARNA BARU. Model yang tidak dikenal tetap disimpan di pesanan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard(title = "Tentang aplikasi") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("ORDERLIST AI 1.0.0", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Aplikasi membaca daftar pesanan sandal dari WhatsApp, mengelompokkan model, warna, ukuran dan qty, " +
                        "lalu membuat file Excel siap cetak. Semua data pesanan disimpan di HP ini.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(24.dp))
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        )
    }
}
