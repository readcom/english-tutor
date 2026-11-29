package eu.readcom.englishtutor.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import kotlinx.serialization.Serializable

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAtMillis: Long,
    val durationSeconds: Int,
    val topic: String,
    val transcript: String,
    val fluencyScore: Int,
    val grammarScore: Int,
    val vocabularyScore: Int,
    val summaryCz: String
)

@Entity(
    tableName = "mistakes",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class MistakeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val userSaid: String,
    val nativeSuggestion: String,
    val explanationCz: String,
    val severity: String // NEEDS_PRACTICE, GOOD, PERFECT
)

@Entity(tableName = "weak_words")
data class WeakWordEntity(
    @PrimaryKey val phrase: String,
    val meaningCz: String,
    val practiceCount: Int = 0,
    val lastSeenMillis: Long
)

data class SessionWithMistakes(
    @Embedded val session: SessionEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "sessionId"
    )
    val mistakes: List<MistakeEntity>
)

@Serializable
data class AnalyzedSessionResult(
    val fluencyScore: Int = 0,
    val grammarScore: Int = 0,
    val vocabularyScore: Int = 0,
    val summaryCz: String = "",
    val mistakes: List<AnalyzedMistake> = emptyList(),
    val weakWords: List<AnalyzedWeakWord> = emptyList()
)

@Serializable
data class AnalyzedMistake(
    val userSaid: String = "",
    val nativeSuggestion: String = "",
    val explanationCz: String = "",
    val severity: String = "NEEDS_PRACTICE"
)

@Serializable
data class AnalyzedWeakWord(
    val phrase: String = "",
    val meaningCz: String = ""
)
