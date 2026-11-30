package com.example.tetrisandroid.network

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class OfflineStatsManager(context: Context) {
    private val prefs = context.getSharedPreferences("offline_stats", Context.MODE_PRIVATE)

    // Храним неотправленные записи как JSON массив
    fun savePendingStat(modeId: String, score: Int, level: Int, isWin: Boolean) {
        val currentList = getPendingStats().toMutableList()
        currentList.add(PendingStat(modeId, score, level, isWin, System.currentTimeMillis()))
        prefs.edit().putString("pending_stats", serializePendingStats(currentList)).apply()
    }

    fun getPendingStats(): List<PendingStat> {
        val str = prefs.getString("pending_stats", "") ?: return emptyList()
        return deserializePendingStats(str)
    }

    fun clearPendingStats() {
        prefs.edit().remove("pending_stats").apply()
    }

    fun removeOldestPendingStat() {
        val currentList = getPendingStats().toMutableList()
        if (currentList.isNotEmpty()) {
            currentList.removeAt(0)
            prefs.edit().putString("pending_stats", serializePendingStats(currentList)).apply()
        }
    }

    private fun serializePendingStats(list: List<PendingStat>): String {
        return list.joinToString("|") { "${it.modeId},${it.score},${it.level},${it.isWin},${it.timestamp}" }
    }

    private fun deserializePendingStats(str: String): List<PendingStat> {
        if (str.isEmpty()) return emptyList()
        return str.split("|").mapNotNull { part ->
            val parts = part.split(",")
            if (parts.size == 5) {
                PendingStat(
                    modeId = parts[0],
                    score = parts[1].toIntOrNull() ?: 0,
                    level = parts[2].toIntOrNull() ?: 1,
                    isWin = parts[3].toBoolean(),
                    timestamp = parts[4].toLongOrNull() ?: 0
                )
            } else null
        }
    }

    data class PendingStat(
        val modeId: String,
        val score: Int,
        val level: Int,
        val isWin: Boolean,
        val timestamp: Long
    )
}