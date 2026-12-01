package com.example.tetrisandroid.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import com.example.tetrisandroid.R.drawable.baseline_visibility_off_24
import com.example.tetrisandroid.R.drawable.sharp_visibility_24
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.tetrisandroid.network.OfflineStatsManager
import com.example.tetrisandroid.network.TetrisApiClient
import kotlinx.coroutines.launch

@Composable
fun AuthDialog(
    isLightTheme: Boolean,
    apiClient: TetrisApiClient,
    onLoggedIn: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val bg = if (isLightTheme) Color.White else Color(0xFF1B263B)
    val txt = if (isLightTheme) Color(0xFF1A1A1A) else Color.White
    val muted = if (isLightTheme) Color(0xFF666666) else Color(0xFFA0AAB5)
    val btnBg = if (isLightTheme) Color(0xFFDCE3ED) else Color(0xFF2E4A66)
    val accent = if (isLightTheme) Color(0xFF007AFF) else Color(0xFF4DA6FF)

    var isRegistering by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }

    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    suspend fun syncPendingStatsSafely(username: String) {
        val offlineManager = OfflineStatsManager(context)
        val pendingStats = offlineManager.getPendingStats()
        android.util.Log.d("SYNC_DEBUG", "User='$username', pending count=${pendingStats.size}")

        if (pendingStats.isNotEmpty()) {
            val records = pendingStats.map {
                TetrisApiClient.GameStatRecord(it.modeId, it.score, it.level, it.isWin)
            }
            val syncResult = apiClient.syncStats(username, records)
            android.util.Log.d("SYNC_DEBUG", "Sync result: isSuccess=${syncResult.isSuccess}, err=${syncResult.exceptionOrNull()?.message}")

            if (syncResult.isSuccess) {
                offlineManager.clearPendingStats()
            }
        }
    }


    Dialog(onDismissRequest = { if (!isLoading) onDismiss() }) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .background(bg, RoundedCornerShape(16.dp))
                .padding(24.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (isRegistering) "РЕГИСТРАЦИЯ" else "ВХОД",
                    color = txt,
                    style = MaterialTheme.typography.headlineMedium
                )
                Spacer(modifier = Modifier.height(24.dp))

                // Поле Логин
                OutlinedTextField(
                    value = username,
                    onValueChange = {
                        username = it.trim()
                        errorMessage = null
                    },
                    label = { Text("Логин") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = txt,
                        unfocusedTextColor = txt,
                        focusedLabelColor = accent,
                        unfocusedLabelColor = muted,
                        focusedBorderColor = accent,
                        unfocusedBorderColor = muted
                    )
                )
                Spacer(modifier = Modifier.height(12.dp))

                // Поле Пароль
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        errorMessage = null
                    },
                    label = { Text("Пароль") },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = if (isRegistering) ImeAction.Next else ImeAction.Done
                    ),
                    trailingIcon = {
                        val iconRes = if (passwordVisible) sharp_visibility_24 else baseline_visibility_off_24
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                painter = painterResource(id = iconRes),
                                contentDescription = if (passwordVisible) "Скрыть пароль" else "Показать пароль"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = txt,
                        unfocusedTextColor = txt,
                        focusedLabelColor = accent,
                        unfocusedLabelColor = muted,
                        focusedBorderColor = accent,
                        unfocusedBorderColor = muted
                    )
                )

                if (isRegistering) {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = {
                            confirmPassword = it
                            errorMessage = null
                        },
                        label = { Text("Повторите пароль") },
                        singleLine = true,
                        visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        trailingIcon = {
                            val iconRes = if (confirmPasswordVisible) sharp_visibility_24 else baseline_visibility_off_24
                            IconButton(onClick = { confirmPasswordVisible = !confirmPasswordVisible }) {
                                Icon(
                                    painter = painterResource(id = iconRes),
                                    contentDescription = if (confirmPasswordVisible) "Скрыть пароль" else "Показать пароль"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = txt,
                            unfocusedTextColor = txt,
                            focusedLabelColor = accent,
                            unfocusedLabelColor = muted,
                            focusedBorderColor = accent,
                            unfocusedBorderColor = muted
                        )
                    )
                }

                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = errorMessage!!,
                        color = Color(0xFFE53935),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = {
                        errorMessage = null
                        if (username.length < 3) {
                            errorMessage = "Логин должен быть не менее 3 символов"
                            return@Button
                        }
                        if (password.length < 4) {
                            errorMessage = "Пароль должен быть не менее 4 символов"
                            return@Button
                        }
                        if (isRegistering && password != confirmPassword) {
                            errorMessage = "Пароли не совпадают"
                            return@Button
                        }

                        isLoading = true
                        scope.launch {
                            if (isRegistering) {
                                val regResult = apiClient.register(username, password)
                                if (regResult.isSuccess) {
                                    val loginResult = apiClient.login(username, password)
                                    if (loginResult.isSuccess) {
                                        val actualUser = loginResult.getOrNull() ?: username
                                        syncPendingStatsSafely(actualUser)
                                        onLoggedIn(actualUser, true)
                                    }
                                } else {
                                    errorMessage = regResult.exceptionOrNull()?.message ?: "Ошибка регистрации"
                                }
                            } else {
                                val loginResult = apiClient.login(username, password)
                                if (loginResult.isSuccess) {
                                    val actualUser = loginResult.getOrNull() ?: username
                                    syncPendingStatsSafely(actualUser)
                                    onLoggedIn(actualUser, false)
                                } else {
                                    errorMessage = loginResult.exceptionOrNull()?.message ?: "Неверный логин или пароль"
                                }
                            }
                            isLoading = false
                        }
                    },
                    enabled = !isLoading && username.isNotBlank() && password.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(if (isRegistering) "Зарегистрироваться" else "Войти", style = MaterialTheme.typography.titleMedium)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Переключатель режима
                Text(
                    text = if (isRegistering) "Уже есть аккаунт? Войти" else "Нет аккаунта? Зарегистрироваться",
                    color = accent,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .clickable(enabled = !isLoading) {
                            isRegistering = !isRegistering
                            errorMessage = null
                            password = ""
                            confirmPassword = ""
                        }
                        .padding(8.dp)
                )

                Spacer(modifier = Modifier.height(8.dp))

                TextButton(
                    onClick = onDismiss,
                    enabled = !isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Отмена", color = muted)
                }
            }
        }
    }
}