package com.example.tetrisandroid.ui.pvp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tetrisandroid.BuildConfig
import com.example.tetrisandroid.network.TetrisApiClient
import com.example.tetrisandroid.pvp.PvpEvent
import com.example.tetrisandroid.pvp.PvpTransport
import com.example.tetrisandroid.pvp.WebSocketTransport
import com.example.tetrisandroid.ui.dialogs.ServerUnavailableDialog
import kotlinx.coroutines.launch
import com.example.tetrisandroid.pvp.PvpEvent.RoomInfo

@Composable
fun PvpOnlineSection(
    isLightTheme: Boolean,
    btnColor: Color,
    txtColor: Color,
    mutedColor: Color,
    username: String,
    nickname: String,
    nameValid: Boolean,
    startLevel: Int,
    enableGarbage: Boolean,
    isPrivate: Boolean,
    onStartGameWithTransport: (transport: PvpTransport, roomId: String?, playerName: String, startLevel: Int, enableGarbage: Boolean) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    var openRooms by remember { mutableStateOf<List<RoomInfo>>(emptyList()) }
    var isLoadingRooms by remember { mutableStateOf(false) }
    var codeInput by remember { mutableStateOf("") }
    var generatedCode by remember { mutableStateOf<String?>(null) }
    var currentTransport by remember { mutableStateOf<PvpTransport?>(null) }
    var isCheckingServer by remember { mutableStateOf(false) }
    var showServerUnavailable by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val apiClient = remember { TetrisApiClient(context) }
    val wsUrl = remember { apiClient.getWsUrl() }

    val refreshRooms = {
        isLoadingRooms = true
        scope.launch {
            val transport = WebSocketTransport(wsUrl)
            transport.connect()
            kotlinx.coroutines.delay(500)
            transport.sendGetRooms()
            val collectedRooms = mutableListOf<RoomInfo>()
            val job = scope.launch {
                transport.events.collect { event ->
                    if (event is PvpEvent.RoomsList) {
                        collectedRooms.clear()
                        collectedRooms.addAll(event.rooms)
                        isLoadingRooms = false
                    }
                }
            }
            kotlinx.coroutines.delay(2000)
            job.cancel()
            transport.disconnect()
            openRooms = collectedRooms
            isLoadingRooms = false
        }
    }

    LaunchedEffect(Unit) { refreshRooms() }

    if (generatedCode == null) {
        Button(
            onClick = {
                focusManager.clearFocus()
                if (nameValid) {
                    isCheckingServer = true
                    scope.launch {
                        val transport = WebSocketTransport(wsUrl)
                        val isServerUp = transport.ping(3000)
                        if (!isServerUp) {
                            isCheckingServer = false
                            showServerUnavailable = true
                        } else {
                            val code = (1..6).map { "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".random() }.joinToString("")
                            generatedCode = code
                            currentTransport = transport
                            transport.connect()
                            transport.createRoom(code, username.trim(), nickname.trim(), startLevel, enableGarbage, isPrivate)
                            isCheckingServer = false
                        }
                    }
                }
            },
            enabled = nameValid && !isCheckingServer,
            colors = ButtonDefaults.buttonColors(containerColor = btnColor, contentColor = txtColor),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(0.9f).height(56.dp)
        ) {
            if (isCheckingServer) CircularProgressIndicator(color = txtColor, modifier = Modifier.size(24.dp))
            else Text("Создать комнату", style = MaterialTheme.typography.titleMedium)
        }
    } else {
        Spacer(Modifier.height(16.dp))
        Text("Ваш код комнаты:", color = mutedColor, style = MaterialTheme.typography.labelMedium)
        Text(generatedCode!!, color = txtColor, style = MaterialTheme.typography.displayMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text("Передайте его другу", color = mutedColor, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(24.dp))

        Button(
            onClick = {
                focusManager.clearFocus()
                currentTransport?.let { transport ->
                    onStartGameWithTransport(transport, generatedCode, nickname.trim(), startLevel, enableGarbage)
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50), contentColor = Color.White),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(0.9f).height(64.dp)
        ) { Text("Войти в эту комнату", style = MaterialTheme.typography.titleMedium) }

        Spacer(Modifier.height(16.dp))
        TextButton(onClick = {
            generatedCode = null
            currentTransport?.disconnect()
            currentTransport = null
        }) { Text("Отменить и создать другую", color = mutedColor) }
    }

    Spacer(Modifier.height(16.dp))

    Text(
        text = "Открытые комнаты:",
        color = txtColor,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp)
    )
    Spacer(Modifier.height(8.dp))

    if (isLoadingRooms) {
        Box(modifier = Modifier.fillMaxWidth(0.9f).height(100.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = mutedColor, modifier = Modifier.size(32.dp))
        }
    } else if (openRooms.isEmpty()) {
        Text("Нет доступных комнат", color = mutedColor, modifier = Modifier.fillMaxWidth(0.9f).padding(16.dp), textAlign = TextAlign.Center)
    } else {
        Column(modifier = Modifier.fillMaxWidth(0.9f)) {
            openRooms.forEach { room ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = btnColor.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(room.roomId, color = txtColor, style = MaterialTheme.typography.titleSmall)
                            Text("Ур. ${room.startLevel} ${if (room.garbageEnabled) "• Мусор" else ""}", color = mutedColor, style = MaterialTheme.typography.bodySmall)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${room.players}/2", color = if (room.players == 2) Color.Red else txtColor, style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = {
                                    if (room.players < 2) {
                                        focusManager.clearFocus()
                                        scope.launch {
                                            val transport = WebSocketTransport(wsUrl)
                                            transport.connect()
                                            currentTransport = transport
                                            transport.joinRoom(room.roomId, username.trim(), nickname.trim())
                                            kotlinx.coroutines.delay(300)
                                            onStartGameWithTransport(transport, room.roomId, nickname.trim(), startLevel, enableGarbage)
                                        }
                                    }
                                },
                                enabled = room.players < 2,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (room.players < 2) Color(0xFF4CAF50) else Color.Gray,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text("Войти", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    Button(onClick = { refreshRooms() }, modifier = Modifier.fillMaxWidth(0.9f).height(40.dp)) {
        Text("Обновить список")
    }

    Spacer(Modifier.height(24.dp))
    Text("— или —", color = mutedColor, style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(16.dp))

    OutlinedTextField(
        value = codeInput,
        onValueChange = { codeInput = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(8) },
        label = { Text("Код комнаты друга") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = Modifier.fillMaxWidth(0.9f)
    )
    Spacer(Modifier.height(16.dp))
    Button(
        onClick = {
            focusManager.clearFocus()
            if (nameValid && codeInput.length in 4..8) {
                isCheckingServer = true
                scope.launch {
                    val transport = WebSocketTransport(wsUrl)
                    val isServerUp = transport.ping(3000)
                    if (!isServerUp) {
                        isCheckingServer = false
                        showServerUnavailable = true
                    } else {
                        transport.connect()
                        currentTransport = transport
                        onStartGameWithTransport(transport, codeInput, nickname.trim(), startLevel, enableGarbage)
                    }
                }
            }
        },
        enabled = nameValid && codeInput.length in 4..8 && !isCheckingServer,
        colors = ButtonDefaults.buttonColors(containerColor = btnColor, contentColor = txtColor),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(0.9f).height(56.dp)
    ) {
        if (isCheckingServer) CircularProgressIndicator(color = txtColor, modifier = Modifier.size(24.dp))
        else Text("Войти по коду", style = MaterialTheme.typography.titleMedium)
    }

    if (showServerUnavailable) {
        ServerUnavailableDialog(
            isLightTheme = isLightTheme,
            serverUrl = BuildConfig.PVP_SERVER_URL,
            onRetry = { showServerUnavailable = false },
            onDismiss = { showServerUnavailable = false }
        )
    }
}