package com.example.data.ai

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.annotation.VisibleForTesting
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class GeminiModelOption(
    val id: String,
    val displayName: String,
    val description: String = ""
)

enum class ScannedPageReaderMode(val storageValue: String, val label: String) {
    ML_KIT_ONLY("mlkit_only", "ML Kit only"),
    ML_KIT_THEN_TESSERACT("mlkit_then_tesseract", "ML Kit, then Tesseract if a heading isn't found"),
    TESSERACT_ONLY("tesseract_only", "Tesseract only");

    companion object {
        fun fromStorageValue(raw: String?): ScannedPageReaderMode {
            return entries.firstOrNull { it.storageValue == raw } ?: ML_KIT_THEN_TESSERACT
        }
    }
}

data class AiSettingsState(
    val hasApiKey: Boolean = false,
    val maskedKeyHint: String = "",
    val selectedModelId: String = "",
    val selectedModelDisplayName: String = "",
    val availableModels: List<GeminiModelOption> = emptyList(),
    val wifiOnly: Boolean = true,
    val cutQuestionsAutomatically: Boolean = true,
    val trimEmptySpaceAutomatically: Boolean = true,
    val consentAccepted: Boolean = false,
    val modelSwitchedNotice: String? = null,
    val notificationPermissionAsked: Boolean = false,
    val scannedPageReaderMode: ScannedPageReaderMode = ScannedPageReaderMode.ML_KIT_THEN_TESSERACT,
    val tesseractPromptHandled: Boolean = false,
    val tesseractHintShown: Boolean = false,
    val tesseractHintVisible: Boolean = false,
    val extraQuestionWords: List<String> = emptyList()
) {
    fun effectiveReaderMode(isTesseractDownloaded: Boolean): ScannedPageReaderMode {
        return if (isTesseractDownloaded) scannedPageReaderMode else ScannedPageReaderMode.ML_KIT_ONLY
    }
}

/**
 * Stores the Gemini API key and AI import preferences in Android Keystore-backed
 * EncryptedSharedPreferences (`studyvault_ai_secrets.xml`).
 * Excluded from Android Auto Backup, data extraction rules, StudyVault .zip backups, and exports.
 * Never logs the API key.
 */
object AiKeyStoreManager {

    const val PREFS_FILE_NAME = "studyvault_ai_secrets"
    private const val KEY_API_KEY = "gemini_api_key"
    private const val KEY_SELECTED_MODEL_ID = "selected_model_id"
    private const val KEY_SELECTED_MODEL_NAME = "selected_model_name"
    private const val KEY_MODELS_JSON = "available_models_json"
    private const val KEY_WIFI_ONLY = "wifi_only"
    private const val KEY_CUT_QUESTIONS_AUTO = "cut_questions_automatically"
    private const val KEY_TRIM_EMPTY_SPACE_AUTO = "trim_empty_space_automatically"
    private const val KEY_CONSENT_ACCEPTED = "consent_accepted"
    private const val KEY_MODEL_SWITCH_NOTICE = "model_switch_notice"
    private const val KEY_NOTIFICATION_PERMISSION_ASKED = "notification_permission_asked"
    private const val KEY_UNSUPPORTED_THINKING_MODELS = "unsupported_thinking_models"
    private const val KEY_SCANNED_PAGE_READER_MODE = "scanned_page_reader_mode"
    private const val KEY_TESSERACT_PROMPT_HANDLED = "tesseract_prompt_handled"
    private const val KEY_TESSERACT_HINT_SHOWN = "tesseract_hint_shown"
    private const val KEY_TESSERACT_HINT_VISIBLE = "tesseract_hint_visible"
    private const val KEY_EXTRA_QUESTION_WORDS = "extra_question_words"

    const val PRIVACY_NOTICE_TEXT =
        "The text of your papers (not the pages or pictures) is sent to Google Gemini using your own key. On Google's free tier, Google may use it to improve its products. Use a paid key to avoid that. Tesseract language files are downloaded from GitHub. Nothing you import is sent."

    const val TERMS_PERMISSION_TEXT =
        "Use only papers you are allowed to use."

    private val lock = Any()

    @Volatile
    private var cachedPrefs: SharedPreferences? = null

    @Volatile
    private var testOverridePrefs: SharedPreferences? = null

    private val _state = MutableStateFlow(AiSettingsState())
    val settingsState: StateFlow<AiSettingsState> = _state.asStateFlow()

    @VisibleForTesting
    fun setTestPrefsOverride(prefs: SharedPreferences?) {
        synchronized(lock) {
            testOverridePrefs = prefs
            cachedPrefs = prefs
        }
    }

    private fun getPrefs(context: Context): SharedPreferences {
        testOverridePrefs?.let { return it }
        cachedPrefs?.let { return it }
        return synchronized(lock) {
            cachedPrefs?.let { return it }
            val appContext = context.applicationContext
            val created = try {
                val masterKey = MasterKey.Builder(appContext)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    appContext,
                    PREFS_FILE_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            } catch (t: Throwable) {
                if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
                    appContext.getSharedPreferences("${PREFS_FILE_NAME}_robolectric_test", Context.MODE_PRIVATE)
                } else {
                    throw SecurityException("Secure key storage unavailable on this device.", t)
                }
            }
            cachedPrefs = created
            created
        }
    }

    fun refreshState(context: Context): AiSettingsState {
        val prefs = getPrefs(context)
        val rawKey = prefs.getString(KEY_API_KEY, "")?.trim().orEmpty()
        val models = decodeModels(prefs.getString(KEY_MODELS_JSON, null))
        val selectedId = prefs.getString(KEY_SELECTED_MODEL_ID, "")?.trim().orEmpty()
        val selectedName = prefs.getString(KEY_SELECTED_MODEL_NAME, "")?.trim().orEmpty()
        val wifiOnly = prefs.getBoolean(KEY_WIFI_ONLY, true)
        val cutAutomatically = prefs.getBoolean(KEY_CUT_QUESTIONS_AUTO, true)
        val trimEmptySpaceAutomatically = prefs.getBoolean(KEY_TRIM_EMPTY_SPACE_AUTO, true)
        val consent = prefs.getBoolean(KEY_CONSENT_ACCEPTED, false)
        val notice = prefs.getString(KEY_MODEL_SWITCH_NOTICE, null)?.takeIf { it.isNotBlank() }
        val notificationAsked = prefs.getBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, false)
        val readerMode = ScannedPageReaderMode.fromStorageValue(
            prefs.getString(KEY_SCANNED_PAGE_READER_MODE, ScannedPageReaderMode.ML_KIT_THEN_TESSERACT.storageValue)
        )
        val tesseractPromptHandled = prefs.getBoolean(KEY_TESSERACT_PROMPT_HANDLED, false)
        val tesseractHintShown = prefs.getBoolean(KEY_TESSERACT_HINT_SHOWN, false)
        val tesseractHintVisible = prefs.getBoolean(KEY_TESSERACT_HINT_VISIBLE, false)
        val extraWords = decodeStringList(prefs.getString(KEY_EXTRA_QUESTION_WORDS, null))
        AiQuestionFinder.setExtraQuestionWords(extraWords)

        val snapshot = AiSettingsState(
            hasApiKey = rawKey.isNotEmpty(),
            maskedKeyHint = buildMaskedHint(rawKey),
            selectedModelId = selectedId,
            selectedModelDisplayName = selectedName.ifBlank { selectedId },
            availableModels = models,
            wifiOnly = wifiOnly,
            cutQuestionsAutomatically = cutAutomatically,
            trimEmptySpaceAutomatically = trimEmptySpaceAutomatically,
            consentAccepted = consent,
            modelSwitchedNotice = notice,
            notificationPermissionAsked = notificationAsked,
            scannedPageReaderMode = readerMode,
            tesseractPromptHandled = tesseractPromptHandled,
            tesseractHintShown = tesseractHintShown,
            tesseractHintVisible = tesseractHintVisible,
            extraQuestionWords = AiQuestionFinder.getExtraQuestionWords()
        )
        _state.value = snapshot
        return snapshot
    }

    fun getApiKey(context: Context): String {
        return getPrefs(context).getString(KEY_API_KEY, "")?.trim().orEmpty()
    }

    fun hasApiKey(context: Context): Boolean {
        return getApiKey(context).isNotEmpty()
    }

    fun saveApiKey(context: Context, key: String) {
        val trimmed = key.trim()
        getPrefs(context).edit().apply {
            if (trimmed.isEmpty()) {
                remove(KEY_API_KEY)
            } else {
                putString(KEY_API_KEY, trimmed)
            }
        }.apply()
        refreshState(context)
    }

    fun removeApiKey(context: Context) {
        getPrefs(context).edit()
            .remove(KEY_API_KEY)
            .remove(KEY_SELECTED_MODEL_ID)
            .remove(KEY_SELECTED_MODEL_NAME)
            .remove(KEY_MODELS_JSON)
            .remove(KEY_MODEL_SWITCH_NOTICE)
            .remove(KEY_UNSUPPORTED_THINKING_MODELS)
            .apply()
        refreshState(context)
    }

    fun getSelectedModelId(context: Context): String {
        val prefs = getPrefs(context)
        val current = prefs.getString(KEY_SELECTED_MODEL_ID, "")?.trim().orEmpty()
        if (current.isNotEmpty()) return current
        val models = decodeModels(prefs.getString(KEY_MODELS_JSON, null))
        return selectNewestFlashModel(models)?.id.orEmpty()
    }

    fun saveAvailableModels(
        context: Context,
        models: List<GeminiModelOption>,
        keepSelectionIfPresent: Boolean = true
    ): GeminiModelOption? {
        val prefs = getPrefs(context)
        val existingId = prefs.getString(KEY_SELECTED_MODEL_ID, "")?.trim().orEmpty()
        val chosen = if (keepSelectionIfPresent && existingId.isNotEmpty()) {
            models.firstOrNull { it.id == existingId } ?: selectNewestFlashModel(models) ?: models.firstOrNull()
        } else {
            selectNewestFlashModel(models) ?: models.firstOrNull()
        }

        prefs.edit().apply {
            putString(KEY_MODELS_JSON, encodeModels(models))
            if (chosen != null) {
                putString(KEY_SELECTED_MODEL_ID, chosen.id)
                putString(KEY_SELECTED_MODEL_NAME, chosen.displayName)
            }
        }.apply()
        refreshState(context)
        return chosen
    }

    fun selectModel(context: Context, model: GeminiModelOption) {
        getPrefs(context).edit()
            .putString(KEY_SELECTED_MODEL_ID, model.id)
            .putString(KEY_SELECTED_MODEL_NAME, model.displayName)
            .apply()
        refreshState(context)
    }

    fun recordModelAutoSwitch(context: Context, newModel: GeminiModelOption) {
        val msg = "Your previously selected model is no longer available. Switched to ${newModel.displayName}."
        getPrefs(context).edit()
            .putString(KEY_SELECTED_MODEL_ID, newModel.id)
            .putString(KEY_SELECTED_MODEL_NAME, newModel.displayName)
            .putString(KEY_MODEL_SWITCH_NOTICE, msg)
            .apply()
        refreshState(context)
    }

    fun clearModelAutoSwitchNotice(context: Context) {
        getPrefs(context).edit().remove(KEY_MODEL_SWITCH_NOTICE).apply()
        refreshState(context)
    }

    fun isWifiOnly(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_WIFI_ONLY, true)
    }

    fun setWifiOnly(context: Context, wifiOnly: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_WIFI_ONLY, wifiOnly).apply()
        refreshState(context)
    }

    fun isCutQuestionsAutomatically(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_CUT_QUESTIONS_AUTO, true)
    }

    fun setCutQuestionsAutomatically(context: Context, cutAutomatically: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_CUT_QUESTIONS_AUTO, cutAutomatically).apply()
        refreshState(context)
    }

    fun isTrimEmptySpaceAutomatically(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_TRIM_EMPTY_SPACE_AUTO, true)
    }

    fun setTrimEmptySpaceAutomatically(context: Context, enabled: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_TRIM_EMPTY_SPACE_AUTO, enabled).apply()
        refreshState(context)
    }

    fun hasAcceptedConsent(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_CONSENT_ACCEPTED, false)
    }

    fun setConsentAccepted(context: Context, accepted: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_CONSENT_ACCEPTED, accepted).apply()
        refreshState(context)
    }

    fun hasAskedNotificationPermission(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, false)
    }

    fun setNotificationPermissionAsked(context: Context, asked: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, asked).apply()
        refreshState(context)
    }

    fun getScannedPageReaderMode(context: Context): ScannedPageReaderMode {
        val raw = getPrefs(context).getString(
            KEY_SCANNED_PAGE_READER_MODE,
            ScannedPageReaderMode.ML_KIT_THEN_TESSERACT.storageValue
        )
        return ScannedPageReaderMode.fromStorageValue(raw)
    }

    fun getEffectiveScannedPageReaderMode(context: Context): ScannedPageReaderMode {
        return if (TesseractOcrManager.hasAnyLanguage(context)) {
            getScannedPageReaderMode(context)
        } else {
            ScannedPageReaderMode.ML_KIT_ONLY
        }
    }

    fun setScannedPageReaderMode(context: Context, mode: ScannedPageReaderMode) {
        getPrefs(context).edit().putString(KEY_SCANNED_PAGE_READER_MODE, mode.storageValue).apply()
        refreshState(context)
    }

    fun isTesseractPromptHandled(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_TESSERACT_PROMPT_HANDLED, false)
    }

    fun setTesseractPromptHandled(context: Context, handled: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_TESSERACT_PROMPT_HANDLED, handled).apply()
        refreshState(context)
    }

    fun hasShownTesseractHint(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_TESSERACT_HINT_SHOWN, false)
    }

    fun triggerTesseractHintOnceIfNeeded(
        context: Context,
        languageHasNoTesseractFile: Boolean = false
    ) {
        if (languageHasNoTesseractFile) return
        if (TesseractOcrManager.isLanguageDownloaded(context, TesseractLanguage.ENGLISH)) return
        if (TesseractOcrManager.hasAnyLanguage(context)) return
        val prefs = getPrefs(context)
        if (prefs.getBoolean(KEY_TESSERACT_HINT_SHOWN, false)) return
        prefs.edit()
            .putBoolean(KEY_TESSERACT_HINT_SHOWN, true)
            .putBoolean(KEY_TESSERACT_HINT_VISIBLE, true)
            .apply()
        refreshState(context)
    }

    fun dismissTesseractHint(context: Context) {
        getPrefs(context).edit()
            .putBoolean(KEY_TESSERACT_HINT_SHOWN, true)
            .putBoolean(KEY_TESSERACT_HINT_VISIBLE, false)
            .apply()
        refreshState(context)
    }

    fun getExtraQuestionWords(context: Context): List<String> {
        val raw = getPrefs(context).getString(KEY_EXTRA_QUESTION_WORDS, null)
        return decodeStringList(raw).mapNotNull { AiQuestionFinder.normalizeExtraQuestionWord(it) }
    }

    fun addExtraQuestionWord(context: Context, rawWord: String): Boolean {
        val normalized = AiQuestionFinder.normalizeExtraQuestionWord(rawWord) ?: return false
        val foldedKey = AiQuestionFinder.foldDiacritics(normalized).uppercase()
        val current = getExtraQuestionWords(context)
        if (current.any { AiQuestionFinder.foldDiacritics(it).uppercase() == foldedKey }) {
            return false
        }
        val updated = current + normalized
        getPrefs(context).edit()
            .putString(KEY_EXTRA_QUESTION_WORDS, encodeStringList(updated))
            .apply()
        AiQuestionFinder.setExtraQuestionWords(updated)
        refreshState(context)
        return true
    }

    fun removeExtraQuestionWord(context: Context, word: String) {
        val targetFolded = AiQuestionFinder.foldDiacritics(word.trim()).uppercase()
        val updated = getExtraQuestionWords(context).filterNot {
            AiQuestionFinder.foldDiacritics(it).uppercase() == targetFolded
        }
        getPrefs(context).edit()
            .putString(KEY_EXTRA_QUESTION_WORDS, encodeStringList(updated))
            .apply()
        AiQuestionFinder.setExtraQuestionWords(updated)
        refreshState(context)
    }

    fun isThinkingUnsupportedForModel(context: Context, modelId: String): Boolean {
        val clean = modelId.trim().removePrefix("models/")
        if (clean.isEmpty()) return false
        val set = getPrefs(context).getStringSet(KEY_UNSUPPORTED_THINKING_MODELS, emptySet()) ?: emptySet()
        return clean in set
    }

    fun markThinkingUnsupportedForModel(context: Context, modelId: String) {
        val clean = modelId.trim().removePrefix("models/")
        if (clean.isEmpty()) return
        val prefs = getPrefs(context)
        val updated = (prefs.getStringSet(KEY_UNSUPPORTED_THINKING_MODELS, emptySet()) ?: emptySet()).toMutableSet()
        if (updated.add(clean)) {
            prefs.edit().putStringSet(KEY_UNSUPPORTED_THINKING_MODELS, updated).apply()
        }
    }

    /**
     * Picks the newest stable "flash" model from [models] by version number and recency.
     */
    fun selectNewestFlashModel(models: List<GeminiModelOption>): GeminiModelOption? {
        if (models.isEmpty()) return null
        val flashModels = models.filter {
            it.id.contains("flash", ignoreCase = true) ||
                it.displayName.contains("flash", ignoreCase = true)
        }
        val pool = flashModels.ifEmpty { models }
        return pool.maxWithOrNull(
            compareBy<GeminiModelOption>(
                { extractMajorMinorScore(it.id) },
                { if (it.id.contains("lite", ignoreCase = true)) 0 else 1 },
                { if (it.id.contains("8b", ignoreCase = true)) 0 else 1 },
                { it.id }
            )
        )
    }

    private fun extractMajorMinorScore(modelId: String): Int {
        val match = Regex("""gemini-(\d+)(?:\.(\d+))?""", RegexOption.IGNORE_CASE).find(modelId)
        val major = match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val minor = match?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
        return major * 100 + minor
    }

    private fun buildMaskedHint(rawKey: String): String {
        if (rawKey.isEmpty()) return ""
        return if (rawKey.length <= 8) {
            "*".repeat(rawKey.length)
        } else {
            "${rawKey.take(4)}...${rawKey.takeLast(4)}"
        }
    }

    private fun encodeModels(models: List<GeminiModelOption>): String {
        val arr = JSONArray()
        models.forEach { m ->
            arr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("displayName", m.displayName)
                    put("description", m.description)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeModels(json: String?): List<GeminiModelOption> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                GeminiModelOption(
                    id = obj.getString("id"),
                    displayName = obj.optString("displayName", obj.getString("id")),
                    description = obj.optString("description", "")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeStringList(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun decodeStringList(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            List(arr.length()) { idx -> arr.optString(idx, "") }
                .filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }
}
