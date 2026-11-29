package eu.readcom.englishtutor.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import eu.readcom.englishtutor.gemini.TutorPrompts
import eu.readcom.englishtutor.service.SessionPhase
import eu.readcom.englishtutor.service.TutorSessionController

@Composable
fun DriveScreen(controller: TutorSessionController) {
    val state by controller.state.collectAsState()
    val listState = rememberLazyListState()

    LaunchedEffect(state.transcript.size) {
        if (state.transcript.isNotEmpty()) {
            listState.animateScrollToItem(state.transcript.lastIndex)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "voicePulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0A1428), TutorColors.BgDeep)
                )
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Horní stavová lišta
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = TutorColors.Sky,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "English Tutor",
                    style = MaterialTheme.typography.headlineSmall
                )
            }

            // Badge audio výstupu (Auto BT vs Telefon)
            Surface(
                shape = RoundedCornerShape(50),
                color = TutorColors.SurfaceElevated,
                border = BorderStroke(1.dp, TutorColors.BorderSubtle)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (state.isBluetoothHandsFree) {
                            Icons.Rounded.BluetoothAudio
                        } else {
                            Icons.Rounded.PhoneAndroid
                        },
                        contentDescription = null,
                        tint = if (state.isBluetoothHandsFree) TutorColors.Teal else TutorColors.TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (state.isBluetoothHandsFree) "Hands-Free" else "Telefon",
                        style = MaterialTheme.typography.labelSmall,
                        color = TutorColors.TextPrimary
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Stavová pilulka
        val statusColor = when (state.phase) {
            SessionPhase.ACTIVE -> TutorColors.Emerald
            SessionPhase.CONNECTING, SessionPhase.ANALYZING -> TutorColors.Sky
            SessionPhase.IDLE -> TutorColors.TextSecondary
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(statusColor)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = state.statusText,
                style = MaterialTheme.typography.bodySmall,
                color = statusColor
            )
        }

        state.errorText?.let { err ->
            Spacer(Modifier.height(8.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF450A0A)),
                border = BorderStroke(1.dp, TutorColors.Rose.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = err,
                    color = Color(0xFFFECACA),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Výběr tématu / scénáře
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(TutorPrompts.DEFAULT_SCENARIOS) { scenario ->
                val selected = state.scenario == scenario
                FilterChip(
                    selected = selected,
                    onClick = { controller.selectScenario(scenario) },
                    enabled = state.phase == SessionPhase.IDLE,
                    label = { Text(scenario) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = TutorColors.Sky.copy(alpha = 0.2f),
                        selectedLabelColor = TutorColors.Sky,
                        containerColor = TutorColors.SurfaceCard,
                        labelColor = TutorColors.TextSecondary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = state.phase == SessionPhase.IDLE,
                        selected = selected,
                        borderColor = TutorColors.BorderSubtle,
                        selectedBorderColor = TutorColors.Sky
                    )
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        // Hlavní kruhové akční tlačítko s pulzujícím halo
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(182.dp)
        ) {
            if (state.phase == SessionPhase.ACTIVE || state.phase == SessionPhase.CONNECTING) {
                val haloColor = if (state.phase == SessionPhase.ACTIVE) {
                    TutorColors.Rose.copy(alpha = 0.22f)
                } else {
                    TutorColors.Sky.copy(alpha = 0.22f)
                }
                Box(
                    modifier = Modifier
                        .size(154.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(haloColor)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(164.dp)
                        .clip(CircleShape)
                        .border(1.dp, TutorColors.Emerald.copy(alpha = 0.25f), CircleShape)
                )
            }

            when (state.phase) {
                SessionPhase.IDLE -> {
                    Box(
                        modifier = Modifier
                            .size(144.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF10B981), Color(0xFF0EA5E9))
                                )
                            )
                            .clickable { controller.startSession() },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Spustit lekci",
                                tint = Color.White,
                                modifier = Modifier.size(52.dp)
                            )
                            Text(
                                text = "START",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }
                }
                SessionPhase.CONNECTING, SessionPhase.ANALYZING -> {
                    Box(
                        modifier = Modifier
                            .size(144.dp)
                            .clip(CircleShape)
                            .background(TutorColors.SurfaceElevated)
                            .border(2.dp, TutorColors.Sky.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                color = TutorColors.Sky,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = if (state.phase == SessionPhase.ANALYZING) "ANALÝZA" else "SPOJUJI",
                                color = TutorColors.Sky,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                SessionPhase.ACTIVE -> {
                    Box(
                        modifier = Modifier
                            .size(144.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFFEF4444), Color(0xFFDC2626))
                                )
                            )
                            .clickable { controller.stopAndAnalyzeSession() },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = "Ukončit lekci",
                                tint = Color.White,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = "UKONČIT",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }
                }
            }
        }

        // Rychlá akční tlačítka během lekce
        if (state.phase == SessionPhase.ACTIVE) {
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = { controller.toggleMute() },
                    border = BorderStroke(1.dp, if (state.isMuted) TutorColors.Rose else TutorColors.BorderSubtle),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (state.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = if (state.isMuted) TutorColors.Rose else TutorColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (state.isMuted) "Ztlumeno" else "Mic",
                        color = if (state.isMuted) TutorColors.Rose else TutorColors.TextPrimary
                    )
                }
                OutlinedButton(
                    onClick = { controller.requestExplainLastMistake() },
                    border = BorderStroke(1.dp, TutorColors.BorderSubtle),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.School, contentDescription = null, tint = TutorColors.Amber, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Chyba", color = TutorColors.TextPrimary)
                }
                OutlinedButton(
                    onClick = { controller.requestNextTopic() },
                    border = BorderStroke(1.dp, TutorColors.BorderSubtle),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = null, tint = TutorColors.Sky, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Téma", color = TutorColors.TextPrimary)
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Živý chat přepis
        if (state.transcript.isEmpty() && state.phase == SessionPhase.IDLE) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = TutorColors.SurfaceCard),
                    border = BorderStroke(1.dp, TutorColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Připraveno k anglické konverzaci",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Klepni na START a mluv přirozeně. AI lektor ti opraví gramatiku i czenglish po každé větě a po skončení jízdy uloží rozbor do karty Rozbory.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TutorColors.TextSecondary
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.transcript) { line ->
                    val isUser = line.speaker == "USER"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                    ) {
                        val bubbleShape = if (isUser) {
                            RoundedCornerShape(16.dp, 4.dp, 16.dp, 16.dp)
                        } else {
                            RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp)
                        }
                        Surface(
                            shape = bubbleShape,
                            color = if (isUser) TutorColors.UserBubble else TutorColors.TutorBubble,
                            border = BorderStroke(
                                1.dp,
                                if (isUser) TutorColors.Sky.copy(alpha = 0.35f) else TutorColors.BorderSubtle
                            ),
                            modifier = Modifier.widthIn(max = 300.dp)
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                Text(
                                    text = if (isUser) "Ty" else "English Tutor",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isUser) TutorColors.Sky else TutorColors.Teal
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = line.text,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
