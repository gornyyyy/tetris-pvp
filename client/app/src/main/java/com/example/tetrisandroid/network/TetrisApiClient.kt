package com.example.tetrisandroid.network

import android.content.Context
import android.util.Log
import com.example.tetrisandroid.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class TetrisApiClient(private val context: Context) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val prefs = context.getSharedPreferences("server_config", Context.MODE_PRIVATE)

    private fun getBaseUrl(): String {
        val tag = "TetrisApi_getBaseUrl"
        val cachedUrl = prefs.getString("cached_server_url", null)
        val resultUrl = cachedUrl ?: BuildConfig.PVP_SERVER_URL.replace("ws://", "http://").replace("wss://", "https://")
        Log.d(tag, "Resolved base URL: $resultUrl (from cache: ${cachedUrl != null})")
        return resultUrl
    }

    fun getWsUrl(): String {
        val tag = "TetrisApi_getWsUrl"
        val cachedWsUrl = prefs.getString("cached_ws_url", null)
        val resultUrl = cachedWsUrl ?: BuildConfig.PVP_SERVER_URL
        Log.d(tag, "Resolved WS URL: $resultUrl (from cache: ${cachedWsUrl != null})")
        return resultUrl
    }

    suspend fun updateServerUrlFromGist(): Boolean = withContext(Dispatchers.IO) {
        val tag = "TetrisApi_updateGist"
        Log.d(tag, "Starting server config update from Gist")
        try {
            val gistUrl = "https://gist.githubusercontent.com/gornyyyy/104dcee3f23a572c315e76d62297f3da/raw/8d723f05b48feb069a90a7a75519688b05dd3213/gistfile1.json"
            val request = Request.Builder().url(gistUrl).build()
            val response = client.newCall(request).execute()

            Log.d(tag, "Gist response code: ${response.code}")
            if (response.isSuccessful) {
                val bodyStr = response.body?.string() ?: ""
                val json = JSONObject(bodyStr)
                val serverUrl = json.optString("server_url", "")
                val wsUrl = json.optString("ws_url", "")

                if (serverUrl.isNotEmpty() || wsUrl.isNotEmpty()) {
                    prefs.edit().apply {
                        if (serverUrl.isNotEmpty()) putString("cached_server_url", serverUrl)
                        if (wsUrl.isNotEmpty()) putString("cached_ws_url", wsUrl)
                        apply()
                    }
                    Log.i(tag, "Successfully updated URLs -> server_url: '$serverUrl', ws_url: '$wsUrl'")
                    return@withContext true
                } else {
                    Log.w(tag, "Gist JSON contained empty URLs")
                }
            } else {
                Log.w(tag, "Failed to fetch Gist. HTTP code: ${response.code}")
            }
            false
        } catch (e: Exception) {
            Log.e(tag, "Exception while updating URLs from Gist", e)
            false
        }
    }

    suspend fun register(username: String, password: String): Result<String> = withContext(Dispatchers.IO) {
        val tag = "TetrisApi_register"
        Log.d(tag, "Attempting registration for user: '$username'")
        try {
            val json = JSONObject().put("username", username).put("password", password).toString()
            val url = "${getBaseUrl()}/api/register"
            val request = Request.Builder().url(url)
                .post(json.toRequestBody("application/json".toMediaType())).build()
            val response = client.newCall(request).execute()

            val responseBody = response.body?.string() ?: ""
            if (response.isSuccessful) {
                Log.i(tag, "User '$username' registered successfully (code: ${response.code})")
                Result.success("Success")
            } else {
                val errorMsg = JSONObject(responseBody).optString("error", "Unknown error")
                Log.w(tag, "Registration failed for '$username' (code: ${response.code}): $errorMsg")
                Result.failure(Exception(errorMsg))
            }
        } catch (e: Exception) {
            Log.e(tag, "Exception during registration for '$username'", e)
            Result.failure(e)
        }
    }

    suspend fun login(username: String, password: String): Result<String> = withContext(Dispatchers.IO) {
        val tag = "TetrisApi_login"
        Log.d(tag, "Attempting login for user: '$username'")
        try {
            val json = JSONObject().put("username", username).put("password", password).toString()
            val url = "${getBaseUrl()}/api/login"
            val request = Request.Builder().url(url)
                .post(json.toRequestBody("application/json".toMediaType())).build()
            val response = client.newCall(request).execute()

            val responseBody = response.body?.string() ?: ""
            if (response.isSuccessful) {
                val body = JSONObject(responseBody)
                val loggedUser = body.optString("username")
                Log.i(tag, "Login successful for user: '$loggedUser' (code: ${response.code})")
                Result.success(loggedUser)
            } else {
                val errorMsg = JSONObject(responseBody).optString("error", "Invalid credentials")
                Log.w(tag, "Login failed for '$username' (code: ${response.code}): $errorMsg")
                Result.failure(Exception(errorMsg))
            }
        } catch (e: Exception) {
            Log.e(tag, "Exception during login for '$username'", e)
            Result.failure(e)
        }
    }

    suspend fun syncStats(username: String, stats: List<GameStatRecord>): Result<Unit> = withContext(Dispatchers.IO) {
        val tag = "TetrisApi_syncStats"
        Log.d(tag, "Syncing ${stats.size} stat records for user: '$username'")
        try {
            val jsonArray = JSONArray()
            stats.forEach { s ->
                jsonArray.put(JSONObject().apply {
                    put("gamemode", s.modeId)
                    put("score", s.score)
                    put("lvl", s.level)
                    put("is_win", s.isWin)
                })
            }
            val json = JSONObject().put("username", username).put("stats", jsonArray).toString()
            val url = "${getBaseUrl()}/api/sync_stats"
            val request = Request.Builder().url(url)
                .post(json.toRequestBody("application/json".toMediaType())).build()
            val response = client.newCall(request).execute()

            if (response.isSuccessful) {
                Log.i(tag, "Stats synced successfully for '$username' (code: ${response.code})")
                Result.success(Unit)
            } else {
                Log.w(tag, "Failed to sync stats for '$username' (code: ${response.code})")
                Result.failure(Exception("Sync failed"))
            }
        } catch (e: Exception) {
            Log.e(tag, "Exception while syncing stats for '$username'", e)
            Result.failure(e)
        }
    }

    suspend fun getStats(username: String): Result<List<GameStatRecord>> = withContext(Dispatchers.IO) {
        val tag = "TetrisApi_getStats"
        Log.d(tag, "Fetching stats for user: '$username'")
        try {
            val url = "${getBaseUrl()}/api/stats/$username"
            val request = Request.Builder().url(url).build()
            val response = client.newCall(request).execute()

            val responseBody = response.body?.string() ?: ""
            if (response.isSuccessful) {
                val body = JSONObject(responseBody)
                val statsArray = body.optJSONArray("stats") ?: JSONArray()
                val stats = mutableListOf<GameStatRecord>()
                for (i in 0 until statsArray.length()) {
                    val obj = statsArray.getJSONObject(i)
                    stats.add(GameStatRecord(
                        modeId = obj.optString("gamemode"),
                        score = obj.optInt("score"),
                        level = obj.optInt("lvl"),
                        isWin = obj.optBoolean("is_win", false)
                    ))
                }
                Log.i(tag, "Fetched ${stats.size} stat records for '$username' (code: ${response.code})")
                Result.success(stats)
            } else {
                Log.w(tag, "Failed to fetch stats for '$username' (code: ${response.code})")
                Result.failure(Exception("Failed to get stats"))
            }
        } catch (e: Exception) {
            Log.e(tag, "Exception while fetching stats for '$username'", e)
            Result.failure(e)
        }
    }

    private val TAG = "LeaderboardAPI"

    suspend fun getLeaderboard(): Result<Map<String, List<LeaderboardEntry>>> = withContext(Dispatchers.IO) {
        val url = "${getBaseUrl()}/api/leaderboard"
        Log.d(TAG, "Запрос таблицы лидеров: GET $url")

        try {
            val request = Request.Builder().url(url).build()
            val response = client.newCall(request).execute()

            Log.d(TAG, "Ответ от сервера получен. HTTP код: ${response.code}")

            if (response.isSuccessful) {
                val rawBody = response.body?.string() ?: ""
                Log.v(TAG, "Тело ответа (JSON): $rawBody")

                val body = JSONObject(rawBody)
                val leaderboardObj = body.optJSONObject("leaderboard") ?: JSONObject()
                val result = mutableMapOf<String, List<LeaderboardEntry>>()

                val modes = listOf("CLASSIC", "FAST", "FINISH")
                for (mode in modes) {
                    val array = leaderboardObj.optJSONArray(mode) ?: JSONArray()
                    val entries = mutableListOf<LeaderboardEntry>()
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        entries.add(LeaderboardEntry(
                            username = obj.optString("username", "Unknown"),
                            score = obj.optInt("score", 0),
                            level = obj.optInt("lvl", 1),
                            isWin = obj.optBoolean("is_win", false)
                        ))
                    }
                    result[mode] = entries
                    Log.d(TAG, "Режим [$mode]: распарсено записей — ${entries.size}")
                }

                Log.i(TAG, "Таблица лидеров успешно загружена")
                Result.success(result)
            } else {
                val errorBody = response.body?.string()
                Log.e(TAG, "Ошибка сервера при загрузке таблицы лидеров. Код: ${response.code}, Сообщение: ${response.message}, Тело: $errorBody")
                Result.failure(Exception("Failed to get leaderboard: ${response.code}"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Исключение при запросе или парсинге таблицы лидеров", e)
            Result.failure(e)
        }
    }

    data class LeaderboardEntry(
        val username: String,
        val score: Int,
        val level: Int,
        val isWin: Boolean
    )

    data class GameStatRecord(val modeId: String, val score: Int, val level: Int, val isWin: Boolean)
}