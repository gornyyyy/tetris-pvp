package com.example.tetrisandroid.data

import android.content.Context
import com.example.tetrisandroid.game.GameMode
import com.example.tetrisandroid.network.OfflineStatsManager

class GameStatsStorage(context: Context) {
    private val prefs = context.getSharedPreferences("tetris_stats", Context.MODE_PRIVATE)
    private val offlineManager = OfflineStatsManager(context)
    private val gameSettings = GameSettings(context)

    /** Связка счёта и уровня для одного игрового сеанса */
    data class GameRecord(val score: Int, val level: Int)

    private fun serializeRecords(records: List<GameRecord>): String {
        return records.joinToString(",") { "${it.score}:${it.level}" }
    }

    private fun deserializeRecords(str: String?): List<GameRecord> {
        if (str.isNullOrEmpty()) return emptyList()
        return str.split(",").mapNotNull { part ->
            val parts = part.split(":")
            if (parts.size == 2) {
                GameRecord(
                    score = parts[0].toIntOrNull() ?: 0,
                    level = parts[1].toIntOrNull() ?: 1
                )
            } else null
        }
    }

    fun getGlobalBestScore(): Int = prefs.getInt("global_best_score", 0)
    fun getGlobalBestLevel(): Int = prefs.getInt("global_best_level", 1)

    private fun saveGlobalBest(score: Int, level: Int) {
        val editor = prefs.edit()
        if (score > getGlobalBestScore()) editor.putInt("global_best_score", score)
        if (level > getGlobalBestLevel()) editor.putInt("global_best_level", level)
        editor.apply()
    }

    /**
     * Возвращает список до 10 лучших результатов для указанного режима.
     * Отсортирован по убыванию счёта, затем по убыванию уровня.
     */
    fun getBestScores(modeId: String): List<GameRecord> {
        val str = prefs.getString("${modeId}_best_scores", "")
        val records = deserializeRecords(str)

        // Обратная совместимость: если новых записей нет, но есть старый сохраненный рекорд,
        // возвращаем его, чтобы он не потерялся и попал в новый список при следующем сохранении.
        if (records.isEmpty()) {
            val oldScore = prefs.getInt("${modeId}_best_score", 0)
            val oldLevel = prefs.getInt("${modeId}_best_level", 1)
            if (oldScore > 0 || oldLevel > 1) {
                return listOf(GameRecord(oldScore, oldLevel))
            }
        }

        return records
    }

    /**
     * Возвращает лучший счёт (первый из топ-10).
     */
    fun getBestScore(modeId: String): Int = getBestScores(modeId).firstOrNull()?.score ?: 0

    /**
     * Возвращает лучший уровень (первый из топ-10).
     */
    fun getBestLevel(modeId: String): Int = getBestScores(modeId).firstOrNull()?.level ?: 1

    fun getGamesPlayed(modeId: String): Int = prefs.getInt("${modeId}_games", 0)
    fun getTotalLines(modeId: String): Int = prefs.getInt("${modeId}_lines", 0)
    fun getWins(modeId: String): Int = prefs.getInt("${modeId}_wins", 0)

    fun saveResult(modeId: String, score: Int, level: Int, lines: Int, won: Boolean = false) {
        val editor = prefs.edit()

        val currentRecords = getBestScores(modeId).toMutableList()
        val newRecord = GameRecord(score, level)

        currentRecords.add(newRecord)
        currentRecords.sortWith(compareByDescending<GameRecord> { it.score }.thenByDescending { it.level })

        val top10 = currentRecords.take(10)
        editor.putString("${modeId}_best_scores", serializeRecords(top10))

        if (top10.isNotEmpty()) {
            editor.putInt("${modeId}_best_score", top10[0].score)
            editor.putInt("${modeId}_best_level", top10[0].level)
        }

        editor.putInt("${modeId}_games", getGamesPlayed(modeId) + 1)
        editor.putInt("${modeId}_lines", getTotalLines(modeId) + lines)
        if (won) editor.putInt("${modeId}_wins", getWins(modeId) + 1)
        editor.apply()

        saveGlobalBest(score, level)

        if (gameSettings.username.isEmpty()) {
            offlineManager.savePendingStat(modeId, score, level, won)
        }
    }

    /** Сброс всей статистики (например, при обновлении). */
    fun resetAllStats() {
        val editor = prefs.edit()
        GameMode.values().forEach { mode ->
            editor.remove("${mode.id}_best_score")
            editor.remove("${mode.id}_best_level")
            editor.remove("${mode.id}_best_scores")
            editor.remove("${mode.id}_games")
            editor.remove("${mode.id}_lines")
            editor.remove("${mode.id}_wins")
        }
        editor.remove("global_best_score")
        editor.remove("global_best_level")
        editor.apply()
    }

    data class OldRecords(val score: Int, val level: Int)

    /**
     * Возвращает текущие глобальные рекорды для диалога обновления.
     */
    fun getOldRecords(): OldRecords = OldRecords(getGlobalBestScore(), getGlobalBestLevel())
}
