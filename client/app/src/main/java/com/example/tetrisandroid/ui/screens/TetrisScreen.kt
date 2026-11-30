package com.example.tetrisandroid.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import com.example.tetrisandroid.audio.GameAudioManager
import com.example.tetrisandroid.data.*
import com.example.tetrisandroid.game.*
import com.example.tetrisandroid.model.PlayerAction
import com.example.tetrisandroid.network.OfflineStatsManager
import com.example.tetrisandroid.network.TetrisApiClient
import com.example.tetrisandroid.pvp.LocalSocketTransport
import com.example.tetrisandroid.pvp.PvpEvent
import com.example.tetrisandroid.pvp.PvpTransport
import com.example.tetrisandroid.pvp.WebSocketTransport
import com.example.tetrisandroid.ui.dialogs.*
import com.example.tetrisandroid.ui.game.GameControlButtons
import com.example.tetrisandroid.ui.game.GameField
import com.example.tetrisandroid.ui.game.GameInfoPanel
import com.example.tetrisandroid.ui.game.PvpGameInfoPanel
import com.example.tetrisandroid.ui.game.UiState
import com.example.tetrisandroid.ui.game.darken
import com.example.tetrisandroid.ui.theme.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class PvpMatchStatus { PLAYING, WAITING_OPPONENT, WINNER, LOSER }

@Composable
fun TetrisScreen(
    mode: GameMode,
    statsStorage: GameStatsStorage,
    gameSettings: GameSettings,
    layoutSettings: LayoutSettings,
    audioSettings: AudioSettings,
    audioManager: GameAudioManager,
    transport: PvpTransport?,
    roomId: String?,
    playerName: String,
    startLevel: Int = 1,
    enableGarbage: Boolean = true,
    onExitToMenu: () -> Unit,
    onRestart: () -> Unit,
    onOpenLayoutEditor: () -> Unit
) {
    val topWeight = layoutSettings.topWeight
    val bottomWeight = layoutSettings.bottomWeight
    val fieldWeight = layoutSettings.fieldWeight
    val panelWeight = layoutSettings.panelWeight
    val btnWidth = layoutSettings.actionButtonWidth.dp
    val btnHeight = layoutSettings.actionButtonHeight.dp
    val hPad = layoutSettings.horizontalPadding.dp
    val nextSize = (136f * (topWeight / 0.75f)).coerceIn(80f, 160f).dp

    val isPvp = mode == GameMode.COMPETITIVE && transport != null

    val game = remember(mode) {
        when (mode) {
            GameMode.CLASSIC -> GameClassic({}, {}, onLineClear = { lines -> audioManager.playLineClear(lines) })
            GameMode.FAST -> GameFast({}, {}, onLineClear = { lines -> audioManager.playLineClear(lines) })
            GameMode.FINISH -> GameWithFinish({}, {}, onLineClear = { lines -> audioManager.playLineClear(lines) })
            GameMode.COMPETITIVE -> GameCompetitive(
                onUpdate = { },
                onGameOver = { },
                onAttack = { },
                onLineClearEvent = { lines -> transport?.sendLineClear(lines) },
                onScoreChanged = { s, l, ln -> transport?.sendScore(s, l, ln) },
                onGameOverEvent = { transport?.sendGameOver() },
                onWinEvent = { transport?.sendWin() },
                onLineClear = { lines -> audioManager.playLineClear(lines) }
            )
        }
    }

    var isPaused by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var openedSettingsFromPause by remember { mutableStateOf(false) }
    var showLeavePauseConfirm by remember { mutableStateOf(false) }
    var showWinDialog by remember { mutableStateOf(false) }
    var showGameOverDialog by remember { mutableStateOf(false) }

    var themeType by remember { mutableStateOf(gameSettings.themeType) }
    var isLightTheme by remember { mutableStateOf(gameSettings.isLightTheme) }
    var highlightColumn by remember { mutableStateOf(gameSettings.highlightColumn) }
    var keepFallenColor by remember { mutableStateOf(gameSettings.keepFallenColor) }

    var bestScore by remember { mutableStateOf(statsStorage.getBestScore(mode.id)) }
    var bestLevel by remember { mutableStateOf(statsStorage.getBestLevel(mode.id)) }
    var statsSaved by remember { mutableStateOf(false) }

    val isClassicOrModern = themeType == ThemeType.CLASSIC || themeType == ThemeType.MODERN
    val darkenFactor = if (isClassicOrModern) 0.7f else 1.0f

    var matchStarted by remember { mutableStateOf(!isPvp) }

    // PvP состояния
    var opponentNickname by remember { mutableStateOf("Соперник") }
    var pvpMatchStatus by remember { mutableStateOf(PvpMatchStatus.PLAYING) }
    var myGameOver by remember { mutableStateOf(false) }
    var opponentGameOver by remember { mutableStateOf(false) }
    var opponentScore by remember { mutableStateOf(0) }
    var opponentLevel by remember { mutableStateOf(1) }
    var opponentLines by remember { mutableStateOf(0) }
    var opponentConnected by remember { mutableStateOf(false) }
    var pvpStatus by remember { mutableStateOf(if (isPvp) "Ожидание соперника..." else "") }
    var showPvpSurrenderConfirm by remember { mutableStateOf(false) }
    var showPvpResult by remember { mutableStateOf(false) }
    var pvpResultVictory by remember { mutableStateOf(false) }

    val background = (if (isLightTheme) LightBackground else DarkBackground).darken(darkenFactor)
    val buttonColor = (if (isLightTheme) LightButton else DarkButton).darken(darkenFactor)
    val buttonPressed = (if (isLightTheme) LightButtonPressed else DarkButtonPressed).darken(darkenFactor)
    val textColor = if (isLightTheme) LightText else DarkText
    val mutedColor = if (isLightTheme) LightMuted else DarkMuted

    val context = LocalContext.current

    var uiState by remember {
        mutableStateOf(
            UiState(
                grid = Array(24) { IntArray(10) },
                activeBlocks = emptyList(),
                activeColorArgb = 0xFF00FFFF.toInt(),
                nextBlocks = emptyList(),
                nextColorArgb = 0xFF00FFFF.toInt(),
                score = 0, level = 1, isRunning = true, linesClearedTotal = 0
            )
        )
    }
    val state = uiState

    fun resolvePvpResultByScore() {
        val iWin = uiState.score > opponentScore
        pvpMatchStatus = if (iWin) PvpMatchStatus.WINNER else PvpMatchStatus.LOSER
        pvpResultVictory = iWin
        showPvpResult = true
    }

    fun refreshUi() {
        uiState = UiState(
            grid = Array(game.grid.size) { r -> game.grid[r].clone() },
            activeBlocks = game.currentShape.getBlocks().map { it.x to it.y },
            activeColorArgb = game.currentShape.colorArgb,
            nextBlocks = game.nextShape.getBlocks().map { it.x to it.y },
            nextColorArgb = game.nextShape.colorArgb,
            score = game.score,
            level = game.level,
            isRunning = game.isRunning,
            clearingLines = game.clearingLines,
            clearProgress = game.clearProgress,
            linesClearedTotal = game.linesClearedTotal
        )

        if (!game.isRunning && !statsSaved) {
            statsSaved = true
            val won = (game as? GameWithFinish)?.isWon == true
            statsStorage.saveResult(mode.id, game.score, game.level, game.linesClearedTotal, won)

            if (!gameSettings.username.isNullOrEmpty()) {
                val offlineManager = OfflineStatsManager(context)
                offlineManager.savePendingStat(mode.id, game.score, game.level, won)

                CoroutineScope(Dispatchers.IO).launch {
                    val apiClient = TetrisApiClient(context)
                    val pendingStats = offlineManager.getPendingStats()
                    if (pendingStats.isNotEmpty()) {
                        val records = pendingStats.map {
                            TetrisApiClient.GameStatRecord(it.modeId, it.score, it.level, it.isWin)
                        }
                        val result = apiClient.syncStats(gameSettings.username, records)
                        if (result.isSuccess) {
                            offlineManager.clearPendingStats()
                        }
                    }
                }
            }

            bestScore = statsStorage.getBestScore(mode.id)
            bestLevel = statsStorage.getBestLevel(mode.id)
            audioManager.stopMusic()
            if (won) audioManager.playWinSfx() else audioManager.playLoseSfx()

            if (isPvp) {
                myGameOver = true
                (game as? GameCompetitive)?.notifyGameOver()

                when {
                    opponentGameOver -> resolvePvpResultByScore()
                    opponentScore > uiState.score -> {
                        pvpMatchStatus = PvpMatchStatus.LOSER
                        pvpResultVictory = false
                        showPvpResult = true
                    }
                    else -> pvpMatchStatus = PvpMatchStatus.WAITING_OPPONENT
                }
            }
        }
    }

    // --- Эффекты (музыка, таймер, диалоги, сеть) ---
    LaunchedEffect(isPvp, transport, roomId, playerName) {
        if (!isPvp || transport == null) return@LaunchedEffect

        if (transport is WebSocketTransport && roomId != null) {
            transport.connect()
            transport.joinRoom(roomId, gameSettings.username, playerName)
        }

        transport.sendReady()

        transport.events.collect { event ->
            when (event) {
                is PvpEvent.Connected -> {
                    if (transport is WebSocketTransport && roomId != null) {
                        transport.joinRoom(roomId, gameSettings.username, playerName)
                    }
                }
                is PvpEvent.Joined -> {
                    opponentConnected = event.opponentConnected
                    event.opponentName?.takeIf { it.isNotBlank() }?.let { opponentNickname = it }
                    pvpStatus = "Соперник подключился, ожидание входа в комнату…"
                }
                is PvpEvent.RoomCreated -> { /* handled in PvpRoomScreen */ }
                is PvpEvent.Start -> {
                    pvpStatus = "Матч начался"
                    audioManager.stopMusic()
                    (game as? GameCompetitive)?.let {
                        it.enableGarbage = event.enableGarbage
                        it.initMatch(event.seed, event.startLevel)
                    }
                    refreshUi()
                    matchStarted = true

                    if (myGameOver) {
                        when {
                            opponentGameOver -> resolvePvpResultByScore()
                            opponentScore > uiState.score -> {
                                pvpMatchStatus = PvpMatchStatus.LOSER
                                pvpResultVictory = false
                                showPvpResult = true
                            }
                            else -> pvpMatchStatus = PvpMatchStatus.WAITING_OPPONENT
                        }
                    }
                }
                is PvpEvent.OpponentScore -> {
                    opponentScore = event.score
                    opponentLevel = event.level
                    opponentLines = event.lines

                    if (!myGameOver && opponentGameOver) {
                        pvpMatchStatus =
                            if (uiState.score > opponentScore) PvpMatchStatus.WINNER else PvpMatchStatus.PLAYING
                    }
                    if (myGameOver && pvpMatchStatus == PvpMatchStatus.WAITING_OPPONENT) {
                        if (event.score > uiState.score) {
                            pvpMatchStatus = PvpMatchStatus.LOSER
                            pvpResultVictory = false
                            showPvpResult = true
                        } else if (opponentGameOver) {
                            val iWin = uiState.score > event.score
                            pvpMatchStatus =
                                if (iWin) PvpMatchStatus.WINNER else PvpMatchStatus.LOSER
                            pvpResultVictory = iWin
                            showPvpResult = true
                        }
                    }
                }
                    PvpEvent.OpponentGameOver -> {
                        opponentGameOver = true
                        pvpStatus = "Соперник заполнил поле"
                        if (myGameOver) resolvePvpResultByScore()
                        else pvpMatchStatus = if (uiState.score > opponentScore) PvpMatchStatus.WINNER else PvpMatchStatus.PLAYING
                    }
                    PvpEvent.OpponentWin -> {
                        opponentGameOver = true
                        if (myGameOver) {
                            pvpMatchStatus = PvpMatchStatus.LOSER
                            pvpResultVictory = false
                            showPvpResult = true
                        }
                    }
                    PvpEvent.OpponentDisconnected -> {
                        opponentConnected = false
                        opponentGameOver = true
                        pvpStatus = "Соперник отключился"
                        if (myGameOver) resolvePvpResultByScore()
                        else pvpMatchStatus = if (uiState.score > opponentScore) PvpMatchStatus.WINNER else PvpMatchStatus.PLAYING
                    }
                    is PvpEvent.Error -> pvpStatus = "Ошибка: ${event.message}"
                    PvpEvent.Disconnected -> {
                        opponentConnected = false
                        pvpStatus = "Отключено"
                    }
                    is PvpEvent.AddGarbage -> {
                        (game as? GameCompetitive)?.receiveGarbage(event.lines)
                        refreshUi()
                    }
                    is PvpEvent.RoomsList -> {
                        /* Игнорируем, это событие используется только в PvpRoomScreen для списка комнат */
                    }
                }
            }
        }

        DisposableEffect(transport) {
            onDispose { transport?.disconnect() }
        }

        LaunchedEffect(Unit) { audioManager.updateGameLevel(uiState.level) }
        LaunchedEffect(showPvpResult) {
            if (showPvpResult) {
                audioManager.playDialogMusic(
                    isWin = pvpResultVictory,
                    isHighScore = state.score > bestScore || state.level > bestLevel
                )
            }
        }
        LaunchedEffect(uiState.level) {
            if (uiState.level > 1) audioManager.playLevelUp()
            audioManager.updateGameLevel(uiState.level)
        }
        DisposableEffect(isPaused, matchStarted) {
            when {
                !matchStarted -> Unit
                isPaused -> audioManager.pauseMusic()
                else -> audioManager.startGameMusic(game.level)
            }
            onDispose { }
        }
        LaunchedEffect(isPaused, matchStarted) {
            val shouldStop = if (isPvp) false else isPaused
            if (shouldStop || !matchStarted) return@LaunchedEffect
            refreshUi()
            while (game.isRunning) { delay(16); game.tick(); refreshUi() }
            refreshUi()
        }
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
            audioManager.pauseMusic()
            audioManager.stopDialogSound()
            if (!isPaused && uiState.isRunning && (!isPvp || matchStarted)) isPaused = true
        }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            if (!isPaused && uiState.isRunning && matchStarted) audioManager.startGameMusic(game.level)
        }
        LaunchedEffect(uiState.isRunning && !isPvp) {
            if (!uiState.isRunning) {
                delay(1300)
                if ((game as? GameWithFinish)?.isWon == true) {
                    showWinDialog = true
                    audioManager.playDialogMusic(isWin = true, isHighScore = true)
                } else {
                    val isAnyHighScore = state.score > bestScore || state.level > bestLevel
                    showGameOverDialog = true
                    audioManager.playDialogMusic(isWin = false, isHighScore = isAnyHighScore)
                }
            }
        }
        LaunchedEffect(themeType) {
            game.saveAsColor = (themeType == ThemeType.MODERN)
        }

        val onPlayerAction: (PlayerAction) -> Unit = { action ->
            if (!isPaused && matchStarted) {
                game.handleInput(action)
                refreshUi()
            }
        }

        // --- UI ---
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(background)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = hPad)
        ) {
            Row(modifier = Modifier.weight(topWeight).fillMaxWidth()) {
                Box(modifier = Modifier.weight(fieldWeight).fillMaxHeight()) {
                    GameField(
                        state = state,
                        variantGrid = game.variantGrid,
                        currentVariantIndex = game.currentShape.variantIndex,
                        highlightColumn = highlightColumn,
                        isLightTheme = isLightTheme,
                        themeType = themeType,
                        keepFallenColor = keepFallenColor,
                        garbageLines = game.garbageLines,
                        garbageProgress = game.garbageProgress
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Box(
                    modifier = Modifier
                        .weight(if (isPvp) panelWeight * 0.85f else panelWeight)
                        .fillMaxHeight()
                ) {
                    if (isPvp) {
                        PvpGameInfoPanel(
                            state = state,
                            opponentNickname = opponentNickname,
                            opponentScore = opponentScore,
                            opponentConnected = opponentConnected,
                            pvpStatus = pvpStatus,
                            pvpMatchStatus = pvpMatchStatus,
                            themeType = themeType,
                            nextVariantIndex = game.nextShape.variantIndex,
                            isLightTheme = isLightTheme,
                            isPaused = isPaused,
                            buttonColor = buttonColor,
                            textColor = textColor,
                            mutedColor = mutedColor,
                            nextSize = nextSize,
                            onPause = { isPaused = true }
                        )
                    } else {
                        GameInfoPanel(
                            mode = mode,
                            state = state,
                            bestScore = bestScore,
                            bestLevel = bestLevel,
                            isLightTheme = isLightTheme,
                            themeType = themeType,
                            nextVariantIndex = game.nextShape.variantIndex,
                            isPaused = isPaused,
                            buttonColor = buttonColor,
                            textColor = textColor,
                            mutedColor = mutedColor,
                            nextSize = nextSize,
                            onPause = { isPaused = true }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Box(modifier = Modifier.weight(bottomWeight).fillMaxWidth()) {
                GameControlButtons(
                    enabled = !isPaused && matchStarted,
                    buttonColor = buttonColor,
                    buttonPressed = buttonPressed,
                    textColor = textColor,
                    btnWidth = btnWidth,
                    btnHeight = btnHeight,
                    onAction = onPlayerAction
                )
            }
        }

        // --- Диалоги ---
        if (isPaused && isPvp) {
            PvpPauseDialog(
                isLightTheme = isLightTheme,
                isWinner = pvpMatchStatus == PvpMatchStatus.WINNER,
                onResume = { isPaused = false },
                onSurrender = { showPvpSurrenderConfirm = true },
                onExitToMenu = {
                    isPaused = false
                    transport?.disconnect() // <-- Исправлено
                    onExitToMenu()
                }
            )
        } else if (isPaused && !isPvp) {
            PauseDialog(
                bestScore = bestScore, bestLevel = bestLevel,
                currentScore = state.score, currentLevel = state.level,
                isLightTheme = isLightTheme,
                onResume = { isPaused = false },
                onRestart = { onRestart() },
                onSettings = { openedSettingsFromPause = true; showSettings = true },
                onExitToMenu = onExitToMenu
            )
        }
        if (showPvpSurrenderConfirm) {
            ConfirmLeavePauseDialog(
                isLightTheme = isLightTheme,
                onConfirm = {
                    showPvpSurrenderConfirm = false
                    isPaused = false
                    (game as? GameCompetitive)?.notifyGameOver()
                    onExitToMenu()
                },
                onDismiss = { showPvpSurrenderConfirm = false }
            )
        }
        if (showPvpResult) {
            PvpResultDialog(
                isVictory = pvpResultVictory,
                myScore = state.score,
                opponentScore = opponentScore,
                isLightTheme = isLightTheme,
                onExitToMenu = {
                    showPvpResult = false
                    audioManager.stopDialogSound()
                    onExitToMenu()
                }
            )
        }
        if (showGameOverDialog) {
            GameOverDialog(
                score = state.score, bestScore = bestScore,
                level = state.level, bestLevel = bestLevel,
                isLightTheme = isLightTheme,
                onRestart = { audioManager.stopDialogSound(); onRestart() },
                onExitToMenu = { audioManager.stopDialogSound(); onExitToMenu() },
                onSettings = { openedSettingsFromPause = false; showSettings = true }
            )
        }
        if (showWinDialog) {
            WinDialog(
                score = state.score, level = state.level,
                isLightTheme = isLightTheme,
                onRestart = { audioManager.stopDialogSound(); onRestart() },
                onExitToMenu = { audioManager.stopDialogSound(); onExitToMenu() }
            )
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
                    if (openedSettingsFromPause) showLeavePauseConfirm = true else onOpenLayoutEditor()
                },
                onClose = { showSettings = false }
            )
        }
        if (showLeavePauseConfirm) {
            ConfirmLeavePauseDialog(
                isLightTheme = isLightTheme,
                onConfirm = { showLeavePauseConfirm = false; isPaused = false; onOpenLayoutEditor() },
                onDismiss = { showLeavePauseConfirm = false; showSettings = true }
            )
        }
    }