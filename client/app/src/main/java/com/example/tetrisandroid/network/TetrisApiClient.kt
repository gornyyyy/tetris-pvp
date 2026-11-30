package com.example.tetrisandroid.network

import android.content.Context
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
import android.util.Log

class TetrisApiClient(private val context: Context) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val prefs = context.getSharedPreferences("server_config", Context.MODE_PRIVATE)

    private fun getBaseUrl(): String {
        val cachedUrl = prefs.getString("cached_server_url", null)
        return cachedUrl ?: BuildConfig.PVP_SERVER_URL.replace("ws://", "http://").replace("wss://", "https://")
    }

    fun getWsUrl(): String {
        val cachedWsUrl = prefs.getString("cached_ws_url", null)
        return cachedWsUrl ?: BuildConfig.PVP_SERVER_URL
    }

    suspend fun updateServerUrlFromGist(): Boolean = withContext(Dispatchers.IO) {
        try {
            val gistUrl = "https://gist.githubusercontent.com/gornyyyy/104dcee3f23a572c315e76d62297f3da/raw/8d723f05b48feb069a90a7a75519688b05dd3213/gistfile1.json"
            val request = Request.Builder().url(gistUrl).build()
            val response = client.newCall(request).execute()

            if (response.isSuccessful) {
                val json = JSONObject(response.body?.string() ?: "")
                val serverUrl = json.optString("server_url", "")
                val wsUrl = json.optString("ws_url", "")

                if (serverUrl.isNotEmpty() || wsUrl.isNotEmpty()) {
                    prefs.edit().apply {
                        if (serverUrl.isNotEmpty()) putString("cached_server_url", serverUrl)
                        if (wsUrl.isNotEmpty()) putString("cached_ws_url", wsUrl)
                        apply()
                    }
                    return@withContext true
                }
            }
            false
        } catch (e: Exception) {
            false
        }
    }

    suspend fun register(username: String, password: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject().put("username", username).put("password", password).toString()
            val request = Request.Builder().url("${getBaseUrl()}/api/register")
                .post(json.toRequestBody("application/json".toMediaType())).build()
            val response = client.newCall(request).execute()
            if (response.isSuccessful) Result.success("Success")
            else Result.failure(Exception(JSONObject(response.body?.string() ?: "").optString("error", "Unknown error")))
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun login(username: String, password: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject().put("username", username).put("password", password).toString()
            val request = Request.Builder().url("${getBaseUrl()}/api/login")
                .post(json.toRequestBody("application/json".toMediaType())).build()
            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                val body = JSONObject(response.body?.string() ?: "")
                Result.success(body.optString("username"))
            } else {
                Result.failure(Exception(JSONObject(response.body?.string() ?: "").optString("error", "Invalid credentials")))
            }
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun syncStats(username: String, stats: List<GameStatRecord>): Result<Unit> = withContext(Dispatchers.IO) {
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
            val request = Request.Builder().url("${getBaseUrl()}/api/sync_stats")
                .post(json.toRequestBody("application/json".toMediaType())).build()
            val response = client.newCall(request).execute()
            if (response.isSuccessful) Result.success(Unit) else Result.failure(Exception("Sync failed"))
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun getStats(username: String): Result<List<GameStatRecord>> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url("${getBaseUrl()}/api/stats/$username").build()
            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                val body = JSONObject(response.body?.string() ?: "")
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
                Result.success(stats)
            } else {
                Result.failure(Exception("Failed to get stats"))
            }
        } catch (e: Exception) { Result.failure(e) }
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