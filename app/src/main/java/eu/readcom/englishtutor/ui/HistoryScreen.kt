package eu.readcom.englishtutor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import eu.readcom.englishtutor.data.AppDatabase
import eu.readcom.englishtutor.service.TutorSessionController
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(
    database: AppDatabase,
    controller: TutorSessionController
) {
    val sessions by database.sessionDao().observeAllSessionsWithMistakes()
        .collectAsState(initial = emptyList())
    val weakWords by database.weakWordDao().observeAllWeakWords()
        .collectAsState(initial = emptyList())

    var busySessionId by remember { mutableStateOf<Long?>(null) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    val dateFmt = remember { SimpleDateFormat("dd.MM.yyyy • HH:mm", Locale.getDefault()) }

    val scoredSessions = sessions.filter { it.session.fluencyScore > 0 }
    val avgFluency = if (scoredSessions.isNotEmpty()) {
        scoredSessions.map { it.session.fluencyScore }.average().toInt()
    } else 0

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0A1428), TutorColors.BgDeep))
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Rozbory jízd",
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(Modifier.height(10.dp))
            // Souhrnné KPI dlaždice
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                KpiCard("Jízd", "${sessions.size}", TutorColors.Sky, Modifier.weight(1f))
                KpiCard("Průměr Fluency", if (avgFluency > 0) "$avgFluency%" else "—", TutorColors.Emerald, Modifier.weight(1f))
                KpiCard("Slovíček", "${weakWords.size}", TutorColors.Teal, Modifier.weight(1f))
            }

            statusBanner?.let { msg ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = TutorColors.Sky
                )
            }
        }

        if (weakWords.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = TutorColors.SurfaceElevated),
                    border = BorderStroke(1.dp, TutorColors.Sky.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            text = "Slabá slovíčka (vrací se do příští jízdy)",
                            style = MaterialTheme.typography.titleSmall,
                            color = TutorColors.Sky,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            weakWords.take(10).forEach { w ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = TutorColors.SurfaceCard,
                                    border = BorderStroke(1.dp, TutorColors.BorderSubtle)
                                ) {
                                    Text(
                                        text = "${w.phrase} · ${w.meaningCz}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TutorColors.TextPrimary,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (sessions.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = TutorColors.SurfaceCard),
                    border = BorderStroke(1.dp, TutorColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Zatím nemáš uloženou žádnou jízdu. Spusť první lekci na kartě Jízda.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TutorColors.TextSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }

        items(sessions, key = { it.session.id }) { item ->
            val s = item.session
            val isBusy = busySessionId == s.id
            Card(
                colors = CardDefaults.cardColors(containerColor = TutorColors.SurfaceCard),
                border = BorderStroke(1.dp, TutorColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = s.topic,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = TutorColors.SurfaceElevated
                        ) {
                            Text(
                                text = "${s.durationSeconds / 60}m ${s.durationSeconds % 60}s",
                                style = MaterialTheme.typography.labelSmall,
                                color = TutorColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = dateFmt.format(Date(s.startedAtMillis)),
                        style = MaterialTheme.typography.labelSmall,
                        color = TutorColors.TextSecondary
                    )

                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ScoreBar("Fluency", s.fluencyScore, Modifier.weight(1f))
                        ScoreBar("Grammar", s.grammarScore, Modifier.weight(1f))
                        ScoreBar("Vocab", s.vocabularyScore, Modifier.weight(1f))
                    }

                    if (s.summaryCz.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = s.summaryCz,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TutorColors.TextPrimary
                        )
                    }

                    if (item.mistakes.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = TutorColors.BorderSubtle)
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item.mistakes.forEach { m ->
                                val badgeColor = when (m.severity) {
                                    "PERFECT" -> TutorColors.Emerald
                                    "GOOD" -> TutorColors.Amber
                                    else -> TutorColors.Rose
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = TutorColors.SurfaceElevated,
                                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(10.dp)) {
                                        Text(
                                            text = m.severity,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = badgeColor,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "„${m.userSaid}“",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TutorColors.TextSecondary
                                        )
                                        Text(
                                            text = "→ ${m.nativeSuggestion}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TutorColors.TextPrimary,
                                            fontWeight = FontWeight.Medium
                                        )
                                        if (m.explanationCz.isNotBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = m.explanationCz,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TutorColors.TextSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            enabled = !isBusy && s.transcript.isNotBlank(),
                            border = BorderStroke(1.dp, TutorColors.BorderSubtle),
                            onClick = {
                                busySessionId = s.id
                                statusBanner = "Analyzuji jízdu znovu..."
                                controller.reanalyzeSession(s) { msg ->
                                    busySessionId = null
                                    statusBanner = msg
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isBusy) "Analyzuji..." else "Znovu analyzovat")
                        }
                        TextButton(
                            enabled = !isBusy,
                            onClick = { controller.deleteSession(s.id) }
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = TutorColors.Rose, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Smazat", color = TutorColors.Rose)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiCard(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = TutorColors.SurfaceCard),
        border = BorderStroke(1.dp, TutorColors.BorderSubtle),
        modifier = modifier
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = TutorColors.TextSecondary)
            Spacer(Modifier.height(2.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, color = accent, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ScoreBar(label: String, score: Int, modifier: Modifier = Modifier) {
    val barColor = when {
        score >= 80 -> TutorColors.Emerald
        score >= 55 -> TutorColors.Amber
        score > 0 -> TutorColors.Rose
        else -> TutorColors.TextSecondary
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(TutorColors.SurfaceElevated)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = TutorColors.TextSecondary)
            Text("$score", style = MaterialTheme.typography.labelSmall, color = barColor, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(5.dp))
        LinearProgressIndicator(
            progress = { (score.coerceIn(0, 100)) / 100f },
            color = barColor,
            trackColor = TutorColors.BorderSubtle,
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(4.dp))
        )
    }
}
