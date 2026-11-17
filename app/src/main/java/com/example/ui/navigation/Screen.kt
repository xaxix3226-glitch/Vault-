package com.example.ui.navigation

sealed interface StudyVaultScreen {
    data object Home : StudyVaultScreen
    data class SubjectHome(val subjectId: Long) : StudyVaultScreen
    data class PracticeProblems(val subjectId: Long) : StudyVaultScreen
    data class TopicQuestions(val subjectId: Long, val topicId: Long, val topicName: String) : StudyVaultScreen
    data class QuestionViewer(
        val title: String,
        val questionIds: List<Long>,
        val initialIndex: Int = 0
    ) : StudyVaultScreen
    data class Favourites(val subjectId: Long) : StudyVaultScreen
    data class QuizSetup(val subjectId: Long) : StudyVaultScreen
    data class QuizFlow(
        val subjectId: Long,
        val questionIds: List<Long>
    ) : StudyVaultScreen
    data class QuizResults(
        val subjectId: Long,
        val score: Int,
        val total: Int,
        val missedQuestionIds: List<Long>
    ) : StudyVaultScreen
    data class Notes(val subjectId: Long) : StudyVaultScreen
    data class ImportEngine(
        val subjectId: Long,
        val targetTopicId: Long? = null,
        val initialDocUri: String? = null,
        val initialDocUris: List<String>? = null,
        val replaceQuestionId: Long? = null,
        val isReplacingAnswer: Boolean = false
    ) : StudyVaultScreen
}
