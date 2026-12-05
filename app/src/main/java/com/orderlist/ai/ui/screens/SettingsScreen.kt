package com.orderlist.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.orderlist.ai.AppContainer
import com.orderlist.ai.data.repo.ThemeMode
import com.orderlist.ai.ui.VmFactory
import com.orderlist.ai.ui.components.BrandRow
import com.orderlist.ai.ui.components.SectionCard
import com.orderlist.ai.ui.components.WarningBanner
import com.orderlist.ai.ui.components.BannerTone
import com.orderlist.ai.ui.viewmodel.SettingsViewModel

@Composable
fun SettingsScreen(
    container: AppContainer,
    viewModel: SettingsViewModel = viewModel(factory = VmFactory.settings(container)),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    var url by rememberSaveable(state.settings.backendUrl) { mutableStateOf(state.settings.backendUrl) }
    var token by rememberSaveable(state.settings.appToken) { mutableStateOf(state.settings.appToken) }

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
            title = "Backend AI",
            subtitle = "API key AI disimpan di server, bukan di aplikasi",
        ) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("URL backend") },
                placeholder = { Text("https://orderlist-ai.onrender.com") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text("Token aplikasi (opsional)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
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
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        viewModel.updateBackendUrl(url)
                        viewModel.updateToken(token)
                    },
                ) { Text("Simpan") }
                OutlinedButton(
                    onClick = {
                        viewModel.updateBackendUrl(url)
                        viewModel.updateToken(token)
                        viewModel.testConnection()
                    },
                    enabled = !state.testing,
                ) {
                    if (state.testing) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text("Tes koneksi")
                }
            }
            state.testResult?.let { result ->
                Spacer(Modifier.height(10.dp))
                WarningBanner(
                    text = result,
                    tone = if (result.startsWith("Terhubung")) BannerTone.INFO else BannerTone.ERROR,
                )
            }
            Spacer(Modifier.height(6.dp))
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
                    text = "APK ini tidak pernah menyimpan API key Gemini/OpenAI. Kunci hanya ada di environment server. " +
                        "Token aplikasi berguna untuk mencegah orang lain memakai backend Anda.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionCard(title = "Tampilan") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = state.settings.themeMode == mode,
                        onClick = { viewModel.updateTheme(mode) },
                        label = { Text(mode.label) },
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
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { /* panduan ada di README repositori */ }) {
                Text("Panduan backend tersedia di README repositori")
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}
