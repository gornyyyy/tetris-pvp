package com.example.tetrisandroid.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.tetrisandroid.audio.GameAudioManager
import com.example.tetrisandroid.data.AudioSettings
import com.example.tetrisandroid.data.GameSettings
import com.example.tetrisandroid.data.GameStatsStorage
import com.example.tetrisandroid.data.LayoutSettings
import com.example.tetrisandroid.data.PatchNote
import com.example.tetrisandroid.data.VersionHandler
import com.example.tetrisandroid.game.GameMode
import com.example.tetrisandroid.network.OfflineStatsManager
import com.example.tetrisandroid.network.TetrisApiClient
import com.example.tetrisandroid.ui.components.ModeSelector
import com.example.tetrisandroid.ui.components.SettingsButton
import com.example.tetrisandroid.ui.components.StartButton
import com.example.tetrisandroid.ui.dialogs.AuthDialog
import com.example.tetrisandroid.ui.dialogs.LeaderboardDialog
import com.example.tetrisandroid.ui.dialogs.SettingsDialog
import com.example.tetrisandroid.ui.dialogs.UpdateDialog
import com.example.tetrisandroid.ui.game.formatScore
import com.example.tetrisandroid.ui.layout.LayoutEditorScreen
import com.example.tetrisandroid.ui.theme.*
import com.example.tetrisandroid.ui.dialogs.StatsDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun MenuScreen(
    gameSettings: GameSettings,
    layoutSettings: LayoutSettings,
    statsStorage: GameStatsStorage,
    audioSettings: AudioSettings,
    audioManager: GameAudioManager,
    oldRecordsOnUpdate: VersionHandler.LegacyRecords?,
    updateNotes: List<PatchNote>,
    onUpdateDialogClose: () -> Unit,
    onNavigateToPvpRoom: () -> Unit,
    onStartSinglePlayerGame: (GameMode) -> Unit,
    initialShowLayoutEditor: Boolean = false,
    onLayoutEditorClosed: () -> Unit = {}
) {
    var isLightTheme by remember { mutableStateOf(gameSettings.isLightTheme) }
    var highlightColumn by remember { mutableStateOf(gameSettings.highlightColumn) }
    var selectedMode by remember { mutableStateOf(gameSettings.lastGameMode) }
    var showSettings by remember { mutableStateOf(false) }
    var showLayoutEditor by remember { mutableStateOf(initialShowLayoutEditor) }
    var showUpdateDialog by remember { mutableStateOf(false) }

    val background = if (isLightTheme) LightBackground else DarkBackground
    val buttonColor = if (isLightTheme) LightButton else DarkButton
    val textColor = if (isLightTheme) LightText else DarkText
    val mutedColor = if (isLightTheme) LightMuted else DarkMuted

    var themeType by remember { mutableStateOf(gameSettings.themeType) }
    var keepFallenColor by remember { mutableStateOf(gameSettings.keepFallenColor) }

    var isLoggedIn by remember { mutableStateOf(!gameSettings.username.isNullOrEmpty()) }
    var showAuthDialog by remember { mutableStateOf(false) }
    var showStatsDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val apiClient = remember { TetrisApiClient(context) }

    var globalLeaderboard by remember { mutableStateOf<Map<String, List<TetrisApiClient.LeaderboardEntry>>>(emptyMap()) }
    var showLeaderboardDialog by remember { mutableStateOf<GameMode?>(null) }

    var showLogoutDialog by remember { mutableStateOf(false) }

    LaunchedEffect(oldRecordsOnUpdate) {
        if (oldRecordsOnUpdate != null) {
            showUpdateDialog = true
        }
    }

    LaunchedEffect(Unit) {
        audioManager.playRandomMenuMusic()
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            val result = apiClient.getLeaderboard()
            if (result.isSuccess) {
                val data = result.getOrNull() ?: emptyMap()

                android.util.Log.d("LeaderboardDebug", "Загруженные ключи: ${data.keys}")
                android.util.Log.d("LeaderboardDebug", "Текущий selectedMode.id: ${selectedMode.id}")
                android.util.Log.d("LeaderboardDebug", "Найдено записей для этого режима: ${data.entries.find { it.key.equals(selectedMode.id, ignoreCase = true) }?.value?.size ?: 0}")

                globalLeaderboard = data
            } else {
                android.util.Log.e("LeaderboardDebug", "Ошибка загрузки лидерборда", result.exceptionOrNull())
            }

            delay(30_000L)
        }
    }
    LaunchedEffect(Unit) {
        while (isActive) {
            val result = apiClient.getLeaderboard()
            if (result.isSuccess) {
                val data = result.getOrNull() ?: emptyMap()

                android.util.Log.d("LeaderboardDebug", "Загруженные ключи: ${data.keys}")
                android.util.Log.d("LeaderboardDebug", "Текущий selectedMode.id: ${selectedMode.id}")
                android.util.Log.d("LeaderboardDebug", "Найдено записей для этого режима: ${data.entries.find { it.key.equals(selectedMode.id, ignoreCase = true) }?.value?.size ?: 0}")

                globalLeaderboard = data
            } else {
                android.util.Log.e("LeaderboardDebug", "Ошибка загрузки лидерборда", result.exceptionOrNull())
            }

            delay(30_000L)
        }
    }


    DisposableEffect(Unit) {
        onDispose {
            if (selectedMode != GameMode.COMPETITIVE) audioManager.stopMusic()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        audioManager.stopDialogSound()
        audioManager.stopMusic()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        audioManager.playRandomMenuMusic()
    }


    suspend fun syncPendingStatsSafely(username: String, isNewRegistration: Boolean = false) {
        val offlineManager = OfflineStatsManager(context)
        val statsStorage = GameStatsStorage(context)
        val recordsToSync = mutableListOf<TetrisApiClient.GameStatRecord>()

        // 1. Берём новые офлайн-игры из очереди
        val pendingStats = offlineManager.getPendingStats()
        pendingStats.forEach {
            recordsToSync.add(TetrisApiClient.GameStatRecord(it.modeId, it.score, it.level, it.isWin))
        }

        // 2. Если очередь пуста или это новая регистрация — подтягиваем старые рекорды из SharedPreferences
        if (recordsToSync.isEmpty() || isNewRegistration) {
            GameMode.values().forEach { mode ->
                val savedScores = statsStorage.getBestScores(mode.id)
                val hasWins = statsStorage.getWins(mode.id) > 0
                savedScores.forEachIndexed { index, record ->
                    if (record.score > 0) {
                        // Чтобы не дублировать записи, которые уже есть в pendingStats
                        val alreadyInPending = recordsToSync.any {
                            it.modeId == mode.id && it.score == record.score && it.level == record.level
                        }
                        if (!alreadyInPending) {
                            recordsToSync.add(
                                TetrisApiClient.GameStatRecord(
                                    modeId = mode.id,
                                    score = record.score,
                                    level = record.level,
                                    isWin = (index == 0 && hasWins)
                                )
                            )
                        }
                    }
                }
            }
        }

        android.util.Log.d("SYNC_DEBUG", "User='$username', total records to sync=${recordsToSync.size}")

        if (recordsToSync.isNotEmpty()) {
            val syncResult = apiClient.syncStats(username, recordsToSync)
            android.util.Log.d("SYNC_DEBUG", "Sync result: isSuccess=${syncResult.isSuccess}, err=${syncResult.exceptionOrNull()?.message}")

            if (syncResult.isSuccess) {
                offlineManager.clearPendingStats()
            }
        }
    }


    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(32.dp))
        Text("TETRIS", color = textColor, style = MaterialTheme.typography.displayMedium)
        Spacer(modifier = Modifier.height(8.dp))
        Text("Выбери режим", color = mutedColor, style = MaterialTheme.typography.bodyMedium)
        Spacer(modifier = Modifier.height(24.dp))

        ModeSelector(
            selectedMode = selectedMode,
            onModeSelected = {
                selectedMode = it
                gameSettings.lastGameMode = it
            },
            buttonColor = buttonColor,
            textColor = textColor,
            mutedColor = mutedColor,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(16.dp))

        StartButton(buttonColor, textColor) {
            if (selectedMode == GameMode.COMPETITIVE) {
                onNavigateToPvpRoom()
            } else {
                audioManager.stopMusic()
                onStartSinglePlayerGame(selectedMode)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        SettingsButton(buttonColor, mutedColor) { showSettings = true }

        Spacer(modifier = Modifier.height(24.dp))

        val top3Entries = globalLeaderboard.entries
            .find { it.key.equals(selectedMode.id, ignoreCase = true) }
            ?.value?.take(3) ?: emptyList()

        ModeStatsCard(
            mode = selectedMode,
            gameSettings = gameSettings,
            statsStorage = statsStorage,
            cardColor = buttonColor,
            textColor = textColor,
            mutedColor = mutedColor,
            globalTop3 = top3Entries,
            onShowLeaderboard = { showLeaderboardDialog = selectedMode }
        )

        Spacer(modifier = Modifier.height(32.dp))
    }

    if (showSettings) {
        SettingsDialog(
            isLightTheme = isLightTheme,
            highlightColumn = highlightColumn,
            audioSettings = audioSettings,
            currentTheme = themeType,
            keepFallenColor = keepFallenColor,
            statsStorage = statsStorage,
            onThemeChange = { themeType = it; gameSettings.themeType = it },
            onLightThemeChange = { isLightTheme = it; gameSettings.isLightTheme = it },
            onHighlightChange = { highlightColumn = it; gameSettings.highlightColumn = it },
            onKeepFallenColorChange = { keepFallenColor = it; gameSettings.keepFallenColor = it },
            onAudioSettingsChanged = { audioManager.updateMusicVolume() },
            onOpenLayoutEditor = {
                showSettings = false

                showLayoutEditor = true
            },
            onClose = { showSettings = false }
        )
    }

    if (showLayoutEditor) {
        LayoutEditorScreen(
            layoutSettings = layoutSettings,
            isLightTheme = isLightTheme,
            onBack = {
                showLayoutEditor = false
                onLayoutEditorClosed()
            }
        )
    }

    if (showUpdateDialog && oldRecordsOnUpdate != null) {
        UpdateDialog(
            oldRecords = oldRecordsOnUpdate,
            updateNotes = updateNotes,
            isLightTheme = isLightTheme,
            onClose = {
                showUpdateDialog = false
                onUpdateDialogClose()
            }
        )
    }

    if (!showLayoutEditor) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            if (isLoggedIn) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Button(
                        onClick = { showStatsDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = buttonColor,
                            contentColor = textColor
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.height(52.dp)
                    ) {
                        Text(
                            text = "Профиль: ${gameSettings.username}",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    TextButton(
                        onClick = { showLogoutDialog = true }
                    ) {
                        Text("Выйти из аккаунта", color = mutedColor)
                    }
                }
            } else {
                Button(
                    onClick = { showAuthDialog = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = buttonColor,
                        contentColor = textColor
                    ),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .padding(bottom = 12.dp)
                        .height(52.dp)
                ) {
                    Text(
                        text = "Вход / Регистрация",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }

    if (showAuthDialog) {
        AuthDialog(
            isLightTheme = isLightTheme,
            apiClient = apiClient,
            onLoggedIn = { newUsername, isNewRegistration ->
                gameSettings.username = newUsername
                isLoggedIn = true
                showAuthDialog = false

                CoroutineScope(Dispatchers.IO).launch {
                    syncPendingStatsSafely(newUsername)

                    if (!isNewRegistration) {
                        val result = apiClient.getStats(newUsername)
                        if (result.isSuccess) {
                            val stats = result.getOrNull() ?: emptyList()
                            statsStorage.resetAllStats()
                            stats.forEach { stat ->
                                statsStorage.saveResult(stat.modeId, stat.score, stat.level, 0, stat.isWin)
                            }
                        }
                    }
                }
            },
            onDismiss = { showAuthDialog = false }
        )
    }


    if (showStatsDialog) {
        StatsDialog(
            isLightTheme = isLightTheme,
            statsStorage = statsStorage,
            onClose = { showStatsDialog = false }
        )
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("Выход из аккаунта") },
            text = { Text("Вы уверены, что хотите выйти из профиля ${gameSettings.username}?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (gameSettings.username != "") {
                            statsStorage.resetAllStats()
                            gameSettings.clearAuth()
                        }
                        else {
                            statsStorage.resetAllStats()
                            gameSettings.clearAuth()
                        }
                        isLoggedIn = false
                        showLogoutDialog = false
                    }
                ) {
                    Text("Выйти", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showLogoutDialog = false }
                ) {
                    Text("Отмена")
                }
            }
        )
    }

    val top10Entries = globalLeaderboard.entries
        .find { it.key.equals(selectedMode.id, ignoreCase = true) }
        ?.value?.take(10) ?: emptyList()

    if (showLeaderboardDialog != null) {
        LeaderboardDialog(
            mode = showLeaderboardDialog!!,
            entries = top10Entries,
            isLightTheme = isLightTheme,
            onClose = { showLeaderboardDialog = null }
        )
    }
}

@Composable
fun ModeStatsCard(
    mode: GameMode,
    gameSettings: GameSettings,
    statsStorage: GameStatsStorage,
    cardColor: Color,
    textColor: Color,
    mutedColor: Color,
    globalTop3: List<TetrisApiClient.LeaderboardEntry>,
    onShowLeaderboard: () -> Unit
) {
    var isLightTheme by remember { mutableStateOf(gameSettings.isLightTheme) }
    val accent = if (isLightTheme) Color(0xFF007AFF) else Color(0xFF4DA6FF)

    if (mode == GameMode.COMPETITIVE) {
        return
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = cardColor),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth(0.9f)
            .clickable { onShowLeaderboard() }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Глобальный топ-3:", color = textColor, style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(4.dp))

            if (globalTop3.isEmpty()) {
                Text("Нет данных", color = mutedColor, style = MaterialTheme.typography.bodySmall)
            } else {
                globalTop3.forEachIndexed { index, entry ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "#${index + 1}.",
                            color = if (index < 3) accent else mutedColor,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.width(24.dp)
                        )
                        Text(
                            text = entry.username,
                            color = textColor,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${entry.score}",
                            color = textColor,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Нажмите, чтобы открыть полный лидерборд",
                color = accent,
                style = MaterialTheme.typography.labelSmall,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}