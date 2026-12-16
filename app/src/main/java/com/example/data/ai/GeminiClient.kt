package com.example.data.ai

import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class GeminiLocateItem(
    val label: String,
    val topicGuess: String,
    val confidence: String,
    val reason: String
)

data class GeminiLocateResponse(
    val items: List<GeminiLocateItem>,
    val notes: String
)

sealed interface GeminiModelsResult {
    data class Success(val models: List<GeminiModelOption>) : GeminiModelsResult
    data class InvalidKey(val reason: String) : GeminiModelsResult
    data class QuotaReached(
        val reason: String,
        val retryAfterSeconds: Long? = null,
        val isDailyQuota: Boolean = false
    ) : GeminiModelsResult
    data class NoInternet(val reason: String) : GeminiModelsResult
    data class Error(val reason: String) : GeminiModelsResult
}

sealed interface GeminiAnalyzeResult {
    data class Success(val response: GeminiLocateResponse) : GeminiAnalyzeResult
    data class InvalidJson(val reason: String) : GeminiAnalyzeResult
    data class InvalidKey(val reason: String) : GeminiAnalyzeResult
    data class ModelUnavailable(val reason: String) : GeminiAnalyzeResult
    data class RateLimited(
        val reason: String,
        val retryAfterSeconds: Long? = null,
        val isDailyQuota: Boolean = false
    ) : GeminiAnalyzeResult
    data class TransientServerError(
        val httpCode: Int,
        val reason: String,
        val retryAfterSeconds: Long? = null
    ) : GeminiAnalyzeResult
    data class NoInternet(val reason: String) : GeminiAnalyzeResult
    data class PaperTooLong(val reason: String = "Paper too long") : GeminiAnalyzeResult
    data class Failure(val reason: String) : GeminiAnalyzeResult
    data object Cancelled : GeminiAnalyzeResult
}

/**
 * Plain HTTPS client for the Google Gemini REST API.
 * Sends ONLY extracted numbered text lines (never PDFs or images) with the
 * system instruction containing `{USER_REQUEST}` as typed.
 * Never logs the API key and always sends it in the `x-goog-api-key` header.
 */
class GeminiClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val httpClient: OkHttpClient = defaultOkHttpClient()
) {

    private val unsupportedThinkingModels: MutableSet<String> =
        Collections.synchronizedSet(mutableSetOf())
    private val activeCallsByJob = ConcurrentHashMap<Long, MutableSet<Call>>()
    private val cancelledJobsInFlight = ConcurrentHashMap.newKeySet<Long>()

    fun cancelActiveCallsForJob(jobId: Long) {
        cancelledJobsInFlight.add(jobId)
        val calls = activeCallsByJob[jobId]?.toList().orEmpty()
        calls.forEach { call ->
            runCatching { call.cancel() }
        }
    }

    fun clearCancelledInFlightFlag(jobId: Long) {
        cancelledJobsInFlight.remove(jobId)
    }

    private fun registerActiveCall(jobId: Long?, call: Call) {
        if (jobId == null) return
        val set = activeCallsByJob.computeIfAbsent(jobId) {
            Collections.synchronizedSet(mutableSetOf())
        }
        set.add(call)
    }

    private fun unregisterActiveCall(jobId: Long?, call: Call) {
        if (jobId == null) return
        activeCallsByJob[jobId]?.remove(call)
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"
        const val CONNECT_TIMEOUT_SECONDS = 20L
        const val CALL_TIMEOUT_SECONDS = 90L

        fun defaultOkHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .writeTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build()
        }

        fun buildLowestThinkingConfigJson(modelId: String): JSONObject {
            val clean = modelId.trim().removePrefix("models/").lowercase()
            return if (clean.contains("gemini-3")) {
                JSONObject().put("thinkingLevel", "minimal")
            } else {
                JSONObject().put("thinkingBudget", 0)
            }
        }

        fun buildHiddenPrompt(subject: String, topic: String, userRequest: String): String {
            val top = topic.trim().ifEmpty { "General" }
            val effReq = userRequest.trim().ifEmpty { top }
            val subj = subject.trim().ifEmpty { "School subject" }
            return "You choose which questions of a school exam paper match the student's request. " +
                "Subject $subj, topic $top. " +
                "Lines look like [p7-l12]. " +
                "Request: $effReq. " +
                "Return ONLY JSON: {items:[{label,topic_guess,confidence:'high'|'medium'|'low',reason}],notes}. " +
                "label is 'Question 3' or a sub-question like '3.2' only when just that part matches. " +
                "Return every match; skip cover, instructions, information and formula sheets; empty list if none. " +
                "No line IDs or page numbers."
        }

        fun buildHiddenPrompt(userRequest: String): String {
            return buildHiddenPrompt(subject = "School subject", topic = "General", userRequest = userRequest)
        }

        fun buildResponseSchemaJson(): JSONObject {
            val itemSchema = JSONObject().apply {
                put("type", "OBJECT")
                put(
                    "properties",
                    JSONObject().apply {
                        put("label", JSONObject().put("type", "STRING"))
                        put("topic_guess", JSONObject().put("type", "STRING"))
                        put(
                            "confidence",
                            JSONObject().apply {
                                put("type", "STRING")
                                put("enum", JSONArray().put("high").put("medium").put("low"))
                            }
                        )
                        put("reason", JSONObject().put("type", "STRING"))
                    }
                )
                put(
                    "required",
                    JSONArray()
                        .put("label")
                        .put("topic_guess")
                        .put("confidence")
                        .put("reason")
                )
            }
            return JSONObject().apply {
                put("type", "OBJECT")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "items",
                            JSONObject().apply {
                                put("type", "ARRAY")
                                put("items", itemSchema)
                            }
                        )
                        put("notes", JSONObject().put("type", "STRING"))
                    }
                )
                put("required", JSONArray().put("items").put("notes"))
            }
        }
    }

    private val cleanBaseUrl = baseUrl.trimEnd('/')

    fun testKeyAndListModels(apiKey: String): GeminiModelsResult {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return GeminiModelsResult.InvalidKey("Please enter a Gemini API key.")
        }

        val collected = mutableListOf<GeminiModelOption>()
        var pageToken: String? = null
        var safetyLoop = 0

        try {
            do {
                safetyLoop++
                val urlBuilder = StringBuilder("$cleanBaseUrl/v1beta/models?pageSize=200")
                if (!pageToken.isNullOrBlank()) {
                    urlBuilder.append("&pageToken=").append(java.net.URLEncoder.encode(pageToken, "UTF-8"))
                }
                val request = Request.Builder()
                    .url(urlBuilder.toString())
                    .get()
                    .header("x-goog-api-key", trimmedKey)
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        return mapListModelsHttpError(
                            code = response.code,
                            body = bodyStr,
                            retryAfter = response.header("Retry-After")?.toLongOrNull()
                        )
                    }
                    val json = JSONObject(bodyStr)
                    val arr = json.optJSONArray("models") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
                        var supportsGenerateContent = false
                        for (m in 0 until methods.length()) {
                            if (methods.optString(m) == "generateContent") {
                                supportsGenerateContent = true
                                break
                            }
                        }
                        if (!supportsGenerateContent) continue

                        val rawName = obj.optString("name", "")
                        val id = rawName.removePrefix("models/").trim()
                        if (id.isEmpty()) continue
                        val displayName = obj.optString("displayName", id).trim().ifEmpty { id }
                        val baseModelId = obj.optString("baseModelId", "").trim()
                        val version = obj.optString("version", "").trim()
                        val description = obj.optString("description", "").trim()

                        val isPreview = id.contains("preview", ignoreCase = true) ||
                            displayName.contains("preview", ignoreCase = true) ||
                            baseModelId.contains("preview", ignoreCase = true) ||
                            version.contains("preview", ignoreCase = true) ||
                            id.contains("exp", ignoreCase = true)
                        if (isPreview) continue

                        collected.add(
                            GeminiModelOption(
                                id = id,
                                displayName = displayName,
                                description = description
                            )
                        )
                    }
                    pageToken = json.optString("nextPageToken", "").takeIf { it.isNotBlank() }
                }
            } while (!pageToken.isNullOrBlank() && safetyLoop < 10)

            val distinctModels = collected.distinctBy { it.id }
            return if (distinctModels.isEmpty()) {
                GeminiModelsResult.Error("No compatible Gemini models were found for this key.")
            } else {
                GeminiModelsResult.Success(distinctModels)
            }
        } catch (e: SocketTimeoutException) {
            return GeminiModelsResult.Error("Connection timed out checking Gemini key.")
        } catch (e: InterruptedIOException) {
            return GeminiModelsResult.Error("Request timed out checking Gemini key.")
        } catch (e: IOException) {
            if (isTimeoutException(e)) {
                return GeminiModelsResult.Error("Request timed out checking Gemini key.")
            }
            return GeminiModelsResult.NoInternet("No internet connection. Check your connection and try again.")
        } catch (t: Throwable) {
            return GeminiModelsResult.Error(t.localizedMessage ?: "Failed to check key.")
        }
    }

    /**
     * Sends ONE text-only generateContent request for a paper (and optional memo)
     * using numbered lines formatted by [AiPdfCutLocator.formatPromptText].
     */
    fun analyzePaperText(
        apiKey: String,
        modelId: String,
        userRequest: String,
        numberedPaperText: String,
        subject: String = "School subject",
        topic: String = "General",
        allowThinkingConfig: Boolean = true,
        onThinkingConfigUnsupported: ((String) -> Unit)? = null,
        jobId: Long? = null
    ): GeminiAnalyzeResult {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return GeminiAnalyzeResult.InvalidKey("Add your Gemini key in Settings > AI import.")
        }
        val cleanModel = modelId.trim().removePrefix("models/")
        if (cleanModel.isEmpty()) {
            return GeminiAnalyzeResult.ModelUnavailable("No Gemini model is selected.")
        }
        if (numberedPaperText.isBlank()) {
            return GeminiAnalyzeResult.Failure("No readable text was extracted from this paper.")
        }
        if (jobId != null && cancelledJobsInFlight.contains(jobId)) {
            return GeminiAnalyzeResult.Cancelled
        }

        val shouldSendThinking = allowThinkingConfig && (cleanModel !in unsupportedThinkingModels)
        val firstAttempt = executeAnalyzeRequest(
            trimmedKey = trimmedKey,
            cleanModel = cleanModel,
            subject = subject,
            topic = topic,
            userRequest = userRequest,
            numberedPaperText = numberedPaperText,
            includeThinkingConfig = shouldSendThinking,
            jobId = jobId
        )

        if (firstAttempt is PublicAttempt && firstAttempt.result is GeminiAnalyzeResult.Cancelled) {
            return GeminiAnalyzeResult.Cancelled
        }

        if (shouldSendThinking && firstAttempt is ThinkingRejectedHttp400) {
            unsupportedThinkingModels.add(cleanModel)
            onThinkingConfigUnsupported?.invoke(cleanModel)
            return executeAnalyzeRequest(
                trimmedKey = trimmedKey,
                cleanModel = cleanModel,
                subject = subject,
                topic = topic,
                userRequest = userRequest,
                numberedPaperText = numberedPaperText,
                includeThinkingConfig = false,
                jobId = jobId
            ).toPublicResult()
        }

        return firstAttempt.toPublicResult()
    }

    private sealed interface InternalAnalyzeAttempt
    private data class PublicAttempt(val result: GeminiAnalyzeResult) : InternalAnalyzeAttempt
    private data class ThinkingRejectedHttp400(val fallbackFailure: GeminiAnalyzeResult) : InternalAnalyzeAttempt

    private fun InternalAnalyzeAttempt.toPublicResult(): GeminiAnalyzeResult = when (this) {
        is PublicAttempt -> result
        is ThinkingRejectedHttp400 -> fallbackFailure
    }

    private fun executeAnalyzeRequest(
        trimmedKey: String,
        cleanModel: String,
        subject: String,
        topic: String,
        userRequest: String,
        numberedPaperText: String,
        includeThinkingConfig: Boolean,
        jobId: Long? = null
    ): InternalAnalyzeAttempt {
        var activeCall: Call? = null
        return try {
            if (jobId != null && cancelledJobsInFlight.contains(jobId)) {
                return PublicAttempt(GeminiAnalyzeResult.Cancelled)
            }
            val payload = JSONObject().apply {
                put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(
                            JSONObject().put("text", buildHiddenPrompt(subject = subject, topic = topic, userRequest = userRequest))
                        )
                    )
                )
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", numberedPaperText))
                            )
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("temperature", 0)
                        put("responseMimeType", "application/json")
                        put("responseSchema", buildResponseSchemaJson())
                        if (includeThinkingConfig) {
                            put("thinkingConfig", buildLowestThinkingConfigJson(cleanModel))
                        }
                    }
                )
            }

            val payloadBytes = payload.toString().toByteArray(Charsets.UTF_8)
            val request = Request.Builder()
                .url("$cleanBaseUrl/v1beta/models/$cleanModel:generateContent")
                .post(payloadBytes.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("x-goog-api-key", trimmedKey)
                .build()

            val call = httpClient.newCall(request)
            activeCall = call
            registerActiveCall(jobId, call)
            if (jobId != null && cancelledJobsInFlight.contains(jobId)) {
                runCatching { call.cancel() }
                return PublicAttempt(GeminiAnalyzeResult.Cancelled)
            }

            call.execute().use { response ->
                if (call.isCanceled() || (jobId != null && cancelledJobsInFlight.contains(jobId))) {
                    return PublicAttempt(GeminiAnalyzeResult.Cancelled)
                }
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val mapped = mapAnalyzeHttpError(
                        code = response.code,
                        body = bodyStr,
                        retryAfter = response.header("Retry-After")?.toLongOrNull()
                    )
                    val mentionsThinking = bodyStr.contains("thinking", ignoreCase = true)
                    if (includeThinkingConfig && (mentionsThinking || (response.code == 400 && mapped !is GeminiAnalyzeResult.InvalidKey && mapped !is GeminiAnalyzeResult.PaperTooLong))) {
                        return ThinkingRejectedHttp400(mapped)
                    }
                    return PublicAttempt(mapped)
                }
                PublicAttempt(parseGenerateContentResponse(bodyStr))
            }
        } catch (e: SocketTimeoutException) {
            if (activeCall?.isCanceled() == true || (jobId != null && cancelledJobsInFlight.contains(jobId))) {
                PublicAttempt(GeminiAnalyzeResult.Cancelled)
            } else {
                PublicAttempt(GeminiAnalyzeResult.TransientServerError(408, "Request timed out.", retryAfterSeconds = 1L))
            }
        } catch (e: InterruptedIOException) {
            if (activeCall?.isCanceled() == true || (jobId != null && cancelledJobsInFlight.contains(jobId))) {
                PublicAttempt(GeminiAnalyzeResult.Cancelled)
            } else {
                PublicAttempt(GeminiAnalyzeResult.TransientServerError(408, "Request timed out.", retryAfterSeconds = 1L))
            }
        } catch (e: IOException) {
            if (activeCall?.isCanceled() == true || (jobId != null && cancelledJobsInFlight.contains(jobId))) {
                PublicAttempt(GeminiAnalyzeResult.Cancelled)
            } else if (isTimeoutException(e)) {
                PublicAttempt(GeminiAnalyzeResult.TransientServerError(408, "Request timed out.", retryAfterSeconds = 1L))
            } else {
                PublicAttempt(GeminiAnalyzeResult.NoInternet("No internet connection."))
            }
        } catch (t: Throwable) {
            if (activeCall?.isCanceled() == true || (jobId != null && cancelledJobsInFlight.contains(jobId))) {
                PublicAttempt(GeminiAnalyzeResult.Cancelled)
            } else {
                PublicAttempt(
                    GeminiAnalyzeResult.Failure(
                        sanitizeNoThinking(
                            t.localizedMessage.orEmpty(),
                            "Failed analyzing paper with Gemini."
                        )
                    )
                )
            }
        } finally {
            activeCall?.let { unregisterActiveCall(jobId, it) }
        }
    }

    private fun isTimeoutException(e: Throwable): Boolean {
        var cur: Throwable? = e
        var depth = 0
        while (cur != null && depth < 5) {
            if (cur is SocketTimeoutException) return true
            val msg = cur.message?.lowercase().orEmpty()
            if (msg.contains("timeout") || msg.contains("timed out")) return true
            cur = cur.cause
            depth++
        }
        return false
    }

    private fun parseGenerateContentResponse(rawJson: String): GeminiAnalyzeResult {
        return try {
            val root = JSONObject(rawJson)
            val candidates = root.optJSONArray("candidates")
                ?: return GeminiAnalyzeResult.InvalidJson("Gemini returned no candidates.")
            if (candidates.length() == 0) {
                return GeminiAnalyzeResult.InvalidJson("Gemini returned an empty response.")
            }
            val content = candidates.getJSONObject(0).optJSONObject("content")
                ?: return GeminiAnalyzeResult.InvalidJson("Gemini returned no content.")
            val parts = content.optJSONArray("parts")
                ?: return GeminiAnalyzeResult.InvalidJson("Gemini returned no text parts.")

            val textBuilder = StringBuilder()
            for (i in 0 until parts.length()) {
                val p = parts.optJSONObject(i) ?: continue
                if (p.has("text")) {
                    textBuilder.append(p.optString("text"))
                }
            }

            val cleaned = stripMarkdownCodeFences(textBuilder.toString().trim())
            if (cleaned.isEmpty()) {
                return GeminiAnalyzeResult.InvalidJson("Gemini returned empty JSON.")
            }
            val obj = JSONObject(cleaned)
            val itemsArray = obj.optJSONArray("items")
                ?: return GeminiAnalyzeResult.InvalidJson("Gemini JSON is missing the 'items' list.")
            val notes = obj.optString("notes", "")
            val parsedItems = buildList {
                for (i in 0 until itemsArray.length()) {
                    val itemObj = itemsArray.optJSONObject(i)
                        ?: return GeminiAnalyzeResult.InvalidJson("Gemini returned a malformed item entry.")
                    val qLabel = itemObj.optString("label", "")
                        .ifBlank { itemObj.optString("question_label", "Question") }
                        .trim()
                        .ifEmpty { "Question" }
                    val topicGuess = itemObj.optString("topic_guess", "").trim()
                    val rawConfidence = itemObj.optString("confidence", "medium").trim().lowercase()
                    val confidence = when (rawConfidence) {
                        "high", "medium", "low" -> rawConfidence
                        else -> "medium"
                    }
                    val reason = itemObj.optString("reason", "").trim()
                    add(
                        GeminiLocateItem(
                            label = qLabel,
                            topicGuess = topicGuess,
                            confidence = confidence,
                            reason = reason
                        )
                    )
                }
            }
            GeminiAnalyzeResult.Success(GeminiLocateResponse(items = parsedItems, notes = notes))
        } catch (t: Throwable) {
            GeminiAnalyzeResult.InvalidJson("Could not parse Gemini JSON response.")
        }
    }


    private fun stripMarkdownCodeFences(text: String): String {
        var s = text.trim()
        if (s.startsWith("```")) {
            val firstNewline = s.indexOf('\n')
            if (firstNewline >= 0) {
                s = s.substring(firstNewline + 1)
            }
            if (s.endsWith("```")) {
                s = s.substring(0, s.length - 3)
            }
        }
        return s.trim()
    }

    private fun parseErrorSummary(body: String): Triple<String, String, Boolean> {
        var message = ""
        var status = ""
        var isDaily = false
        runCatching {
            val root = JSONObject(body)
            val err = root.optJSONObject("error") ?: root
            message = err.optString("message", "")
            status = err.optString("status", "")
            val lowerAll = body.lowercase()
            isDaily = lowerAll.contains("perday") ||
                lowerAll.contains("per_day") ||
                lowerAll.contains("per day") ||
                lowerAll.contains("daily") ||
                lowerAll.contains("requestsperday") ||
                lowerAll.contains("daily_limit") ||
                lowerAll.contains("quota_exhausted_daily")
        }
        if (message.isBlank()) {
            val lower = body.lowercase()
            isDaily = lower.contains("perday") ||
                lower.contains("per_day") ||
                lower.contains("per day") ||
                lower.contains("daily")
        }
        return Triple(status, message, isDaily)
    }

    private fun mapListModelsHttpError(code: Int, body: String, retryAfter: Long?): GeminiModelsResult {
        val (status, message, isDaily) = parseErrorSummary(body)
        val combined = "$status $message $body".lowercase()
        return when {
            code == 429 || status == "RESOURCE_EXHAUSTED" || combined.contains("quota") -> {
                GeminiModelsResult.QuotaReached(
                    reason = "Quota reached. Wait a moment or check your Gemini plan.",
                    retryAfterSeconds = retryAfter,
                    isDailyQuota = isDaily
                )
            }
            code == 401 || code == 403 || (code == 400 && combined.contains("api_key")) || combined.contains("api key not valid") -> {
                GeminiModelsResult.InvalidKey("Invalid key. Check that you copied the full Gemini API key.")
            }
            code in 500..599 -> {
                GeminiModelsResult.Error("Gemini is temporarily unavailable (HTTP $code). Try again.")
            }
            else -> {
                GeminiModelsResult.Error(sanitizeNoThinking(message, "Request failed (HTTP $code)."))
            }
        }
    }

    private fun sanitizeNoThinking(raw: String, fallback: String): String {
        val trimmed = raw.trim()
        return if (trimmed.isEmpty() || trimmed.contains("thinking", ignoreCase = true)) {
            fallback
        } else {
            trimmed
        }
    }

    private fun mapAnalyzeHttpError(code: Int, body: String, retryAfter: Long?): GeminiAnalyzeResult {
        val (status, message, isDaily) = parseErrorSummary(body)
        val combined = "$status $message $body".lowercase()
        return when {
            code == 429 || status == "RESOURCE_EXHAUSTED" -> {
                val dailyDetected = isDaily || (retryAfter != null && retryAfter >= 3600L)
                GeminiAnalyzeResult.RateLimited(
                    reason = if (dailyDetected) {
                        AiImportJobEntityQuotaText.PAUSED_DAILY
                    } else {
                        "Rate limit reached (429). Waiting to retry."
                    },
                    retryAfterSeconds = retryAfter,
                    isDailyQuota = dailyDetected
                )
            }
            code == 413 || isRequestTooLargeError(code, combined) -> {
                GeminiAnalyzeResult.PaperTooLong("Paper too long")
            }
            code == 401 || code == 403 || (code == 400 && (combined.contains("api_key") || combined.contains("api key"))) -> {
                GeminiAnalyzeResult.InvalidKey("Invalid Gemini key. Update your key in Settings > AI import.")
            }
            code == 404 || (code == 400 && combined.contains("model") && (combined.contains("not found") || combined.contains("not supported") || combined.contains("deprecated"))) -> {
                GeminiAnalyzeResult.ModelUnavailable(sanitizeNoThinking(message, "Selected Gemini model is unavailable."))
            }
            code in 500..599 -> {
                GeminiAnalyzeResult.TransientServerError(
                    httpCode = code,
                    reason = "Gemini server error ($code). Retrying.",
                    retryAfterSeconds = retryAfter
                )
            }
            else -> {
                GeminiAnalyzeResult.Failure(
                    sanitizeNoThinking(message, "Gemini returned HTTP $code.")
                )
            }
        }
    }

    private fun isRequestTooLargeError(code: Int, combinedLower: String): Boolean {
        if (code == 413) return true
        if (code != 400) return false
        return combinedLower.contains("too large") ||
            combinedLower.contains("request entity") ||
            combinedLower.contains("payload size") ||
            combinedLower.contains("request size") ||
            combinedLower.contains("context length") ||
            (combinedLower.contains("token") && (
                combinedLower.contains("exceed") ||
                    combinedLower.contains("limit") ||
                    combinedLower.contains("maximum") ||
                    combinedLower.contains("too many")
                ))
    }
}

private object AiImportJobEntityQuotaText {
    const val PAUSED_DAILY = "Daily Gemini quota reached."
}
