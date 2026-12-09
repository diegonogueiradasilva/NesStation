package com.nesstation.app.ui.achievements

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R
import com.nesstation.app.achievements.LocalAchievements
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val AchPrimaryText = Color(0xFF1E2A3A)
private val AchSecondaryText = Color(0xFF4A5568)
private val AchGold = Color(0xFFF1C40F)
private val AchGoldDark = Color(0xFF9A7B00)
private val AchCardBg = Color.White.copy(alpha = 0.9f)
private val AchUnlockedBg = Color(0xFFFFF8E1)

/**
 * ★★ v7 — Tela de conquistas locais.
 *
 * NÃO é chamada por nenhuma rota ainda: o integrador liga esta tela nas
 * rotas (ver relatório da v7 — ponto exato em NesApp.kt e na tela inicial).
 * Ao abrir, avalia as conquistas ([LocalAchievements.evaluate]) — as que
 * acabaram de desbloquear ganham o selo "Novo!" nesta abertura.
 */
@Composable
fun AchievementsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var evaluation: LocalAchievements.Evaluation? by remember { mutableStateOf<LocalAchievements.Evaluation?>(null) }

    LaunchedEffect(Unit) {
        evaluation = LocalAchievements.evaluate(context)
    }

    val eval = evaluation
    val newIds = remember(eval) { eval?.newlyUnlocked?.map { it.def.id }?.toSet() ?: emptySet() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF2F4F8))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Voltar", tint = AchPrimaryText)
                }
                Text(
                    stringResource(R.string.v7_ach_title),
                    color = AchPrimaryText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f)
                )
                Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = AchGoldDark)
            }

            if (eval == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.v7_ach_loading),
                        color = AchSecondaryText,
                        fontSize = 13.sp
                    )
                }
                return@Column
            }

            // ---- Resumo ----
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SummaryChip(
                    label = stringResource(R.string.v7_ach_points, eval.totalPoints),
                    modifier = Modifier.weight(1f)
                )
                SummaryChip(
                    label = stringResource(R.string.v7_ach_unlocked_count, eval.unlockedCount, eval.states.size),
                    modifier = Modifier.weight(1f)
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    SectionHeader(stringResource(R.string.v7_ach_section_play))
                }
                items(eval.states.filter { it.def.category == "play" }, key = { state: LocalAchievements.State -> state.def.id }) { state: LocalAchievements.State ->
                    AchievementCard(state = state, isNew = newIds.contains(state.def.id))
                }
                item {
                    SectionHeader(stringResource(R.string.v7_ach_section_netplay))
                }
                items(eval.states.filter { it.def.category == "netplay" }, key = { state: LocalAchievements.State -> state.def.id }) { state: LocalAchievements.State ->
                    AchievementCard(state = state, isNew = newIds.contains(state.def.id))
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun SummaryChip(label: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(AchCardBg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = AchPrimaryText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        color = AchPrimaryText,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
    )
}

@Composable
private fun AchievementCard(state: LocalAchievements.State, isNew: Boolean) {
    val context = LocalContext.current
    val unlocked = state.unlocked
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (unlocked) AchUnlockedBg else AchCardBg)
            .padding(14.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (unlocked) Icons.Rounded.EmojiEvents else Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = if (unlocked) AchGoldDark else Color(0xFF8899AA),
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(state.def.titleRes),
                        color = AchPrimaryText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        stringResource(state.def.descRes),
                        color = AchSecondaryText,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                Text(
                    stringResource(R.string.v7_ach_points, state.def.points),
                    color = if (unlocked) AchGoldDark else AchSecondaryText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(8.dp))
            if (unlocked) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isNew) {
                        Text(
                            stringResource(R.string.v7_ach_new),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(AchGoldDark)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        if (state.unlockedAt > 0L) {
                            stringResource(
                                R.string.v7_ach_unlocked_on,
                                SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(state.unlockedAt))
                            )
                        } else {
                            stringResource(R.string.v7_ach_unlocked)
                        },
                        color = AchGoldDark,
                        fontSize = 11.sp
                    )
                }
            } else {
                LinearProgressIndicator(
                    progress = { state.progress },
                    color = AchGoldDark,
                    trackColor = Color(0xFFE2E8F0),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    formatProgress(context, state),
                    color = AchSecondaryText,
                    fontSize = 11.sp
                )
            }
        }
    }
}

/** "25 min / 30 min" ou "3 / 5" conforme a métrica. */
private fun formatProgress(context: android.content.Context, state: LocalAchievements.State): String {
    return when (state.def.metric) {
        LocalAchievements.Metric.TIME_SINGLE_GAME_MS,
        LocalAchievements.Metric.TIME_TOTAL_MS -> {
            context.getString(
                R.string.v7_ach_progress_time,
                formatDuration(state.current),
                formatDuration(state.target)
            )
        }
        else -> context.getString(
            R.string.v7_ach_progress_count,
            state.current.toString(),
            state.target.toString()
        )
    }
}

/** 90_000 ms -> "1 min"; 3_700_000 ms -> "1 h 2 min". Sem aspas duplas. */
private fun formatDuration(ms: Long): String {
    val totalMin = ms / 60_000L
    if (totalMin < 1L) return "0 min"
    if (totalMin < 60L) return "$totalMin min"
    val h = totalMin / 60L
    val m = totalMin % 60L
    return if (m == 0L) "$h h" else "$h h $m min"
}
