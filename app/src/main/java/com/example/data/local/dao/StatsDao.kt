package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class SubjectCardCounts(
    val subjectId: Long,
    val questionCount: Int,
    val paperCount: Int
)

@Dao
interface StatsDao {
    @Query(
        """
        SELECT subjects.id AS subjectId,
            (SELECT COUNT(questions.id) FROM questions
                INNER JOIN topics ON questions.topicId = topics.id
                WHERE topics.subjectId = subjects.id
                  AND questions.deletedAt IS NULL
                  AND topics.deletedAt IS NULL) AS questionCount,
            (SELECT COUNT(*) FROM papers
                WHERE papers.subjectId = subjects.id
                  AND papers.deletedAt IS NULL) AS paperCount
        FROM subjects
        WHERE subjects.deletedAt IS NULL
        """
    )
    fun getSubjectCardCounts(): Flow<List<SubjectCardCounts>>

    @Query("SELECT COUNT(*) FROM subjects WHERE deletedAt IS NULL")
    fun getTotalSubjects(): Flow<Int>

    @Query("SELECT COUNT(*) FROM topics WHERE deletedAt IS NULL")
    fun getTotalTopics(): Flow<Int>

    @Query("SELECT COUNT(*) FROM questions WHERE deletedAt IS NULL")
    fun getTotalQuestions(): Flow<Int>

    @Query("SELECT COUNT(*) FROM questions WHERE isFavourite = 1 AND deletedAt IS NULL")
    fun getTotalFavourites(): Flow<Int>
}
