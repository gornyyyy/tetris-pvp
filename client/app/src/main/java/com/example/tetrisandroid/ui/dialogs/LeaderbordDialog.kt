package com.example.tetrisandroid.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.tetrisandroid.game.GameMode
import com.example.tetrisandroid.network.TetrisApiClient
import com.example.tetrisandroid.ui.game.formatScore

@Composable
fun LeaderboardDialog(
    mode: GameMode,
    entries: List<TetrisApiClient.LeaderboardEntry>,
    isLightTheme: Boolean,
    onClose: () -> Unit
) {
    val bg = if (isLightTheme) Color.White else Color(0xFF1B263B)
    val txt = if (isLightTheme) Color(0xFF1A1A1A) else Color.White
    val muted = if (isLightTheme) Color(0xFF666666) else Color(0xFFA0AAB5)
    val accent = if (isLightTheme) Color(0xFF007AFF) else Color(0xFF4DA6FF)
    val btnBg = if (isLightTheme) Color(0xFFDCE3ED) else Color(0xFF2E4A66)

    Dialog(onDismissRequest = onClose) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .background(bg, RoundedCornerShape(16.dp))
                .padding(10.dp)
        ) {
            Column {
                Text(
                    text = "ЛИДЕРБОРД: ${mode.displayName}",
                    color = txt,
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState())
                        .background(muted.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    if (entries.isEmpty()) {
                        Text(
                            text = "Пока нет записей",
                            color = muted,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 24.dp).align(Alignment.CenterHorizontally)
                        )
                    } else {
                        entries.forEachIndexed { index, entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "#${index + 1}",
                                    color = if (index < 3) accent else muted,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.width(36.dp)
                                )
                                Text(
                                    text = entry.username,
                                    color = txt,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 16.sp),
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                Text(
                                    text = formatScore(entry.score),
                                    color = txt,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.width(80.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.End
                                )
                                Text(
                                    text = "Ур. ${entry.level}",
                                    color = muted,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.width(50.dp)
                                )
                            }
                            if (index < entries.lastIndex) {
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