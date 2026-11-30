package com.example.tetrisandroid.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.tetrisandroid.data.AudioSettings
import com.example.tetrisandroid.data.GameStatsStorage
import com.example.tetrisandroid.data.ThemeType
import com.example.tetrisandroid.game.GameMode
import com.example.tetrisandroid.ui.game.formatScore

@Composable
fun StatsDialog(
    isLightTheme: Boolean,
    statsStorage: GameStatsStorage,
    onClose: () -> Unit
) {
    val bg = if (isLightTheme) Color.White else Color(0xFF1B263B)
    val txt = if (isLightTheme) Color(0xFF1A1A1A) else Color.White
    val muted = if (isLightTheme) Color(0xFF666666) else Color(0xFFA0AAB5)
    val accent = if (isLightTheme) Color(0xFF007AFF) else Color(0xFF4DA6FF)
    val btnBg = if (isLightTheme) Color(0xFFDCE3ED) else Color(0xFF2E4A66)

    // Фильтруем только одиночные режимы для локальной статистики
    val availableModes = listOf(GameMode.CLASSIC, GameMode.FAST, GameMode.FINISH)
    var selectedMode by remember { mutableStateOf(availableModes.first()) }

    // Получаем актуальные данные для выбранного режима
    val records = statsStorage.getBestScores(selectedMode.id)
    val gamesPlayed = statsStorage.getGamesPlayed(selectedMode.id)
    val totalLines = statsStorage.getTotalLines(selectedMode.id)
    val wins = statsStorage.getWins(selectedMode.id)

    Dialog(onDismissRequest = onClose) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .background(bg, RoundedCornerShape(16.dp))
                .padding(20.dp)
        ) {
            Column {
                Text("СТАТИСТИКА", color = txt, style = MaterialTheme.typography.headlineMedium)
                Spacer(modifier = Modifier.height(16.dp))

                // Переключатель режимов (адаптирован из вашего примера)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(muted.copy(alpha = 0.2f), RoundedCornerShape(12.dp)),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    availableModes.forEach { mode ->
                        val isSelected = selectedMode == mode
                        TextButton(
                            onClick = { selectedMode = mode },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = when (mode) {
                                    GameMode.CLASSIC -> "Классика"
                                    GameMode.FAST -> "Фаст"
                                    GameMode.FINISH -> "Финиш"
                                    else -> mode.id
                                },
                                color = if (isSelected) txt else muted,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatItem("Игр", gamesPlayed.toString(), txt, muted)
                    StatItem("Линий", totalLines.toString(), txt, muted)
                    if (selectedMode == GameMode.FINISH) {
                        StatItem("Побед", wins.toString(), txt, muted)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text("Топ-10 результатов", color = txt, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))

                // Список топ-10 с прокруткой
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp) // Ограничиваем высоту, чтобы диалог влезал в экран
                        .verticalScroll(rememberScrollState())
                        .background(muted.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    if (records.isEmpty()) {
                        Text(
                            text = "Пока нет записей. Сыграйте партию!",
                            color = muted,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 24.dp).align(Alignment.CenterHorizontally)
                        )
                    } else {
                        records.forEachIndexed { index, record ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Номер места
                                Text(
                                    text = "#${index + 1}",
                                    color = if (index < 3) accent else muted,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.width(36.dp)
                                )

                                // Счёт
                                Text(
                                    text = formatScore(record.score),
                                    color = txt,
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f)
                                )

                                // Уровень
                                Text(
                                    text = "Ур. ${record.level}",
                                    color = muted,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            if (index < records.lastIndex) {
                                Divider(color = muted.copy(alpha = 0.3f), thickness = 1.dp)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = onClose,
                    colors = ButtonDefaults.buttonColors(containerColor = btnBg, contentColor = txt),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Закрыть", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun StatItem(label: String, value: String, txt: Color, muted: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, color = txt, style = MaterialTheme.typography.headlineSmall)
        Text(text = label, color = muted, style = MaterialTheme.typography.labelMedium)
    }
}