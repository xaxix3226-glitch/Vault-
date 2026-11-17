package com.example.data.local.entity

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class NoteAttachment(
    val id: String = UUID.randomUUID().toString(),
    val filePath: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long = 0L
) {
    fun isImage(): Boolean = mimeType.startsWith("image/")
    fun isPdf(): Boolean = mimeType == "application/pdf"

    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("id", id)
            put("filePath", filePath)
            put("displayName", displayName)
            put("mimeType", mimeType)
            put("sizeBytes", sizeBytes)
        }
    }

    companion object {
        fun fromJson(json: JSONObject): NoteAttachment {
            return NoteAttachment(
                id = json.optString("id", UUID.randomUUID().toString()),
                filePath = json.optString("filePath", ""),
                displayName = json.optString("displayName", "Attachment"),
                mimeType = json.optString("mimeType", "application/octet-stream"),
                sizeBytes = json.optLong("sizeBytes", 0L)
            )
        }

        fun listToJsonString(list: List<NoteAttachment>): String {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun listFromJsonString(jsonStr: String?): List<NoteAttachment> {
            if (jsonStr.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(jsonStr)
                val result = ArrayList<NoteAttachment>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i)
                    if (obj != null) {
                        result.add(fromJson(obj))
                    }
                }
                result
            } catch (e: Exception) {
                emptyList()
            }
        }
    }
}
