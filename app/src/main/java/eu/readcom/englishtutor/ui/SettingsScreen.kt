package eu.readcom.englishtutor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import eu.readcom.englishtutor.BuildConfig
import eu.readcom.englishtutor.data.SecurePrefs
import eu.readcom.englishtutor.gemini.GeminiSessionAnalyzer
import eu.readcom.englishtutor.update.OtaManifest
import eu.readcom.englishtutor.update.OtaUpdater
import eu.readcom.englishtutor.update.UpdateCheckResult
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(prefs: SecurePrefs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val updater = remember { OtaUpdater() }
    val analyzer = remember { GeminiSessionAnalyzer() }

    var apiKey by remember { mutableStateOf(prefs.geminiApiKey) }
    var liveModel by remember { mutableStateOf(prefs.liveModel) }
    var analysisModel by remember { mutableStateOf(prefs.analysisModel) }
    var voice by remember { mutableStateOf(prefs.voiceName) }
    var level by remember { mutableStateOf(prefs.cefrLevel) }
    var immediateCorrections by remember { mutableStateOf(prefs.immediateCorrections) }
    var otaUrl by remember { mutableStateOf(prefs.otaManifestUrl) }

    var savedMessage by remember { mutableStateOf<String?>(null) }
    var diagResult by remember { mutableStateOf<String?>(null) }
    var discoveredModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var diagBusy by remember { mutableStateOf(false) }

    var otaStatus by remember { mutableStateOf<String?>(null) }
    var availableManifest by remember { mutableStateOf<OtaManifest?>(null) }
    var downloadProgress by remember { mutableIntStateOf(-1) }

    val voices = listOf("Kore", "Puck", "Charon", "Fenrir", "Aoede")
    val levels = listOf("A2", "B1", "B2", "C1")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0A1428), TutorColors.BgDeep))
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Nastavení",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = "English Tutor ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
            style = MaterialTheme.typography.labelMedium,
            color = TutorColors.TextSecondary
        )

        // Karta 1: Gemini API & Modely
        SettingsSectionCard(title = "Gemini AI & Modely") {
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it; savedMessage = null },
                label = { Text("Gemini API Key (AI Studio)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = liveModel,
                onValueChange = { liveModel = it; savedMessage = null },
                label = { Text("Gemini Live API Model") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = analysisModel,
                onValueChange = { analysisModel = it; savedMessage = null },
                label = { Text("Analysis Model (auto = nejnovější)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(
                enabled = !diagBusy,
                border = BorderStroke(1.dp, TutorColors.BorderSubtle),
                onClick = {
                    diagBusy = true
                    diagResult = "Testuji API a načítám dostupné Flash modely..."
                    discoveredModels = emptyList()
                    scope.launch {
                        val (msg, models) = analyzer.testApiAndGetModels(apiKey.trim())
                        diagResult = msg
                        discoveredModels = models
                        diagBusy = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (diagBusy) "Testuji..." else "Otestovat API klíč a modely")
            }

            diagResult?.let { msg ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = TutorColors.SurfaceElevated),
                    border = BorderStroke(1.dp, TutorColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(msg, style = MaterialTheme.typography.bodySmall)
                        if (discoveredModels.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilterChip(
                                    selected = analysisModel.equals("auto", ignoreCase = true),
                                    onClick = { analysisModel = "auto"; savedMessage = null },
                                    label = { Text("auto") }
                                )
                                discoveredModels.forEach { m ->
                                    FilterChip(
                                        selected = analysisModel == m,
                                        onClick = { analysisModel = m; savedMessage = null },
                                        label = { Text(m) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Karta 2: Výuka & Hlas
        SettingsSectionCard(title = "Výuka & Hlas lektora") {
            Text("Úroveň angličtiny (CEFR)", style = MaterialTheme.typography.labelLarge, color = TutorColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                levels.forEach { lvl ->
                    FilterChip(
                        selected = level == lvl,
                        onClick = { level = lvl; savedMessage = null },
                        label = { Text(lvl) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TutorColors.Sky.copy(alpha = 0.2f),
                            selectedLabelColor = TutorColors.Sky
                        )
                    )
                }
            }

            Text("Hlas lektora", style = MaterialTheme.typography.labelLarge, color = TutorColors.TextSecondary)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                voices.forEach { v ->
                    FilterChip(
                        selected = voice == v,
                        onClick = { voice = v; savedMessage = null },
                        label = { Text(v) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TutorColors.Teal.copy(alpha = 0.2f),
                            selectedLabelColor = TutorColors.Teal
                        )
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Okamžité opravy za jízdy", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Vypnuto = plynulá konverzace, opravy jen na vyžádání a po dojezdu",
                        style = MaterialTheme.typography.bodySmall,
                        color = TutorColors.TextSecondary
                    )
                }
                Switch(
                    checked = immediateCorrections,
                    onCheckedChange = { immediateCorrections = it; savedMessage = null }
                )
            }
        }

        // Karta 3: OTA Aktualizace
        SettingsSectionCard(title = "OTA Aktualizace (GitHub Releases)") {
            OutlinedTextField(
                value = otaUrl,
                onValueChange = { otaUrl = it; savedMessage = null },
                label = { Text("Update Manifest URL (version.json)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    border = BorderStroke(1.dp, TutorColors.BorderSubtle),
                    onClick = {
                        otaStatus = "Kontroluji aktualizace..."
                        availableManifest = null
                        scope.launch {
                            when (val res = updater.checkForUpdate(otaUrl)) {
                                is UpdateCheckResult.UpdateAvailable -> {
                                    availableManifest = res.manifest
                                    otaStatus = "Nová verze ${res.manifest.versionName} (build ${res.manifest.versionCode}): ${res.manifest.changelog}"
                                }
                                is UpdateCheckResult.UpToDate -> {
                                    otaStatus = "Máš nejnovější verzi (${res.currentVersion})."
                                }
                                is UpdateCheckResult.Error -> {
                                    otaStatus = res.message
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Zkontrolovat update")
                }

                availableManifest?.let { manifest ->
                    Button(
                        enabled = downloadProgress < 0,
                        colors = ButtonDefaults.buttonColors(containerColor = TutorColors.Emerald),
                        onClick = {
                            downloadProgress = 0
                            otaStatus = "Stahuji ${manifest.versionName}..."
                            scope.launch {
                                val res = updater.downloadAndInstall(context, manifest.apkUrl) { pct ->
                                    downloadProgress = pct
                                }
                                downloadProgress = -1
                                otaStatus = if (res.isFailure) {
                                    "Chyba instalace: ${res.exceptionOrNull()?.message}"
                                } else {
                                    "Instalátor otevřen."
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Aktualizovat")
                    }
                }
            }

            if (downloadProgress >= 0) {
                LinearProgressIndicator(
                    progress = { downloadProgress / 100f },
                    color = TutorColors.Sky,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            otaStatus?.let { st ->
                Text(st, style = MaterialTheme.typography.bodySmall, color = TutorColors.Sky)
            }
        }

        Button(
            onClick = {
                prefs.geminiApiKey = apiKey
                prefs.liveModel = liveModel
                prefs.analysisModel = analysisModel
                prefs.voiceName = voice
                prefs.cefrLevel = level
                prefs.immediateCorrections = immediateCorrections
                prefs.otaManifestUrl = otaUrl
                savedMessage = "Uloženo (klíč zašifrován v zařízení)."
            },
            colors = ButtonDefaults.buttonColors(containerColor = TutorColors.Sky),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Uložit nastavení", color = TutorColors.BgDeep, fontWeight = FontWeight.Bold)
        }

        savedMessage?.let { msg ->
            Text(msg, color = TutorColors.Emerald, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = TutorColors.SurfaceCard),
        border = BorderStroke(1.dp, TutorColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TutorColors.Sky
            )
            content()
        }
    }
}
