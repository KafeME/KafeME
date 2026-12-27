package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.J2meGame
import kotlinx.coroutines.flow.Flow

@Dao
interface GameDao {
    @Query("SELECT * FROM j2me_games ORDER BY lastPlayedAt DESC, addedAt DESC")
    fun observeAllGames(): Flow<List<J2meGame>>

    @Query("SELECT COUNT(*) FROM j2me_games")
    suspend fun getGameCount(): Int

    @Query("SELECT * FROM j2me_games WHERE id = :id LIMIT 1")
    suspend fun getGameById(id: Long): J2meGame?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGame(game: J2meGame): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(games: List<J2meGame>)

    @Query("UPDATE j2me_games SET playCount = playCount + 1, lastPlayedAt = :timestamp WHERE id = :id")
    suspend fun markPlayed(id: Long, timestamp: Long = System.currentTimeMillis())

    @Query("DELETE FROM j2me_games WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM j2me_games WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("UPDATE j2me_games SET title = :title, iconLocalPath = :iconLocalPath, soundBank = :soundBank WHERE id = :id")
    suspend fun updateTitleAndIcon(id: Long, title: String, iconLocalPath: String?, soundBank: String?)

    @Query("UPDATE j2me_games SET soundBank = NULL WHERE soundBank = :soundBank")
    suspend fun clearSoundBankReferences(soundBank: String)

    @Query("UPDATE j2me_games SET shaderPreset = :shaderPreset WHERE id = :id")
    suspend fun updateShaderPreset(id: Long, shaderPreset: String?)

    @Query("UPDATE j2me_games SET shaderPreset = :shaderPreset WHERE symbianUid = :uid AND platform = 'SYMBIAN'")
    suspend fun updateSymbianShaderPresetByUid(uid: Long, shaderPreset: String?)

    @Query("DELETE FROM j2me_games WHERE sourceType = :sourceType")
    suspend fun deleteBySourceType(sourceType: String)
}
