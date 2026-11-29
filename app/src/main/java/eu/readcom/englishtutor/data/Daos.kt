package eu.readcom.englishtutor.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
    @Insert
    suspend fun insertSession(session: SessionEntity): Long

    @Update
    suspend fun updateSession(session: SessionEntity)

    @Insert
    suspend fun insertMistakes(mistakes: List<MistakeEntity>)

    @Query("DELETE FROM mistakes WHERE sessionId = :sessionId")
    suspend fun deleteMistakesForSession(sessionId: Long)

    @Transaction
    @Query("SELECT * FROM sessions ORDER BY startedAtMillis DESC")
    fun observeAllSessionsWithMistakes(): Flow<List<SessionWithMistakes>>

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun deleteSession(id: Long)
}

@Dao
interface WeakWordDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(words: List<WeakWordEntity>)

    @Query("SELECT * FROM weak_words ORDER BY lastSeenMillis DESC LIMIT :limit")
    suspend fun getRecentWeakWords(limit: Int = 10): List<WeakWordEntity>

    @Query("SELECT * FROM weak_words ORDER BY lastSeenMillis DESC")
    fun observeAllWeakWords(): Flow<List<WeakWordEntity>>

    @Query("DELETE FROM weak_words WHERE phrase = :phrase")
    suspend fun deleteWord(phrase: String)
}
