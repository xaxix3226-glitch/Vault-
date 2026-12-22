package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import org.json.JSONArray

@Entity(
    tableName = "reference_sheets",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["subjectId"])]
)
data class ReferenceSheetEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val subjectId: Long,
    val name: String,
    val allTopics: Boolean = true,
    val topicIdsJson: String = "[]",
    val imagePathsJson: String = "[]",
    val lastViewedIndex: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null
) {
    fun getTopicIds(): List<Long> = parseTopicIds(topicIdsJson)

    fun getImagePaths(): List<String> = parseImagePaths(imagePathsJson)

    fun matchesTopic(topicId: Long?): Boolean {
        if (allTopics) return true
        if (topicId == null || topicId <= 0L) return false
        return topicId in getTopicIds()
    }

    companion object {
        const val DEFAULT_NAME = "Formula sheet"

        fun parseTopicIds(json: String?): List<Long> {
            if (json.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val v = arr.optLong(i, -1L)
                        if (v > 0L && v !in this) add(v)
                    }
                }
            }.getOrDefault(emptyList())
        }

        fun encodeTopicIds(ids: List<Long>): String {
            val arr = JSONArray()
            ids.distinct().filter { it > 0L }.forEach { arr.put(it) }
            return arr.toString()
        }

        fun parseImagePaths(json: String?): List<String> {
            if (json.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val p = arr.optString(i, "").trim()
                        if (p.isNotEmpty()) add(p)
                    }
                }
            }.getOrDefault(emptyList())
        }

        fun encodeImagePaths(paths: List<String>): String {
            val arr = JSONArray()
            paths.map { it.trim() }.filter { it.isNotEmpty() }.forEach { arr.put(it) }
            return arr.toString()
        }
    }
}
