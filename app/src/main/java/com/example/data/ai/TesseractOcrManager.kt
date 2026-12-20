package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class TesseractLanguage(
    val code: String,
    val displayName: String,
    val approxSizeBytes: Long,
    val approxSizeLabel: String,
    val defaultPathSegment: String
) {
    ENGLISH(
        code = "eng",
        displayName = "English",
        approxSizeBytes = 4_113_088L,
        approxSizeLabel = "4.1 MB",
        defaultPathSegment = "eng.traineddata"
    ),
    AFRIKAANS(
        code = "afr",
        displayName = "Afrikaans",
        approxSizeBytes = 2_652_786L,
        approxSizeLabel = "2.7 MB",
        defaultPathSegment = "afr.traineddata"
    )
}

data class TesseractLangUiState(
    val language: TesseractLanguage,
    val isDownloaded: Boolean = false,
    val downloadedBytes: Long = 0L,
    val isDownloading: Boolean = false,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = language.approxSizeBytes,
    val errorMessage: String? = null
) {
    val progressFraction: Float?
        get() = if (isDownloading && totalBytes > 0L) {
            (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }
}

data class TesseractDownloadUiState(
    val languages: Map<TesseractLanguage, TesseractLangUiState> = TesseractLanguage.entries.associateWith {
        TesseractLangUiState(language = it)
    }
) {
    val isAnyDownloaded: Boolean
        get() = languages.values.any { it.isDownloaded }

    fun stateFor(language: TesseractLanguage): TesseractLangUiState =
        languages[language] ?: TesseractLangUiState(language = language)
}

object TesseractOcrManager {
    private const val TAG = "TesseractOcrManager"
    const val TESSDATA_DIR_NAME = "tessdata"
    private const val OFFICIAL_TESSDATA_FAST_BASE_URL =
        "https://github.com/tesseract-ocr/tessdata_fast/raw/main/"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ocrLock = Any()
    private val activeCalls = ConcurrentHashMap<TesseractLanguage, Call>()
    private val activeJobs = ConcurrentHashMap<TesseractLanguage, Job>()
    private val cancelledFlags = ConcurrentHashMap<TesseractLanguage, Boolean>()

    @Volatile
    private var baseUrlOverride: String? = null

    @Volatile
    private var networkCheckOverride: ((Context, Boolean) -> Boolean)? = null

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val _uiState = MutableStateFlow(TesseractDownloadUiState())
    val uiState: StateFlow<TesseractDownloadUiState> = _uiState.asStateFlow()

    @VisibleForTesting
    fun setBaseUrlOverrideForTesting(baseUrl: String?) {
        baseUrlOverride = baseUrl
    }

    @VisibleForTesting
    fun setNetworkCheckOverrideForTesting(check: ((Context, Boolean) -> Boolean)?) {
        networkCheckOverride = check
    }

    fun getTessdataDir(context: Context): File {
        return File(context.applicationContext.filesDir, TESSDATA_DIR_NAME)
    }

    fun getTrainedDataFile(context: Context, language: TesseractLanguage): File {
        return File(getTessdataDir(context), "${language.code}.traineddata")
    }

    fun isLanguageDownloaded(context: Context, language: TesseractLanguage): Boolean {
        val file = getTrainedDataFile(context, language)
        return file.exists() && file.isFile && file.length() > 0L
    }

    fun hasAnyLanguage(context: Context): Boolean {
        return TesseractLanguage.entries.any { isLanguageDownloaded(context, it) }
    }

    fun getAvailableLanguageSpec(context: Context): String {
        return TesseractLanguage.entries
            .filter { isLanguageDownloaded(context, it) }
            .joinToString("+") { it.code }
    }

    /**
     * Resolves which downloaded Tesseract language file(s) to use for a paper.
     * When [languageCode] has no Tesseract file (for example isiZulu, isiXhosa, Sesotho,
     * Sepedi, Setswana, Tshivenda, Xitsonga, or Afrikaans when not downloaded),
     * falls back to English ("eng") without reporting a missing download.
     */
    fun resolveLanguageSpecForPaper(context: Context, languageCode: String? = null): String {
        val appContext = context.applicationContext
        val hasEng = isLanguageDownloaded(appContext, TesseractLanguage.ENGLISH)
        val hasAfr = isLanguageDownloaded(appContext, TesseractLanguage.AFRIKAANS)
        val cleanCode = languageCode?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

        return when {
            cleanCode == null -> getAvailableLanguageSpec(appContext)
            cleanCode == "af" || cleanCode == "afr" -> when {
                hasAfr && hasEng -> "${TesseractLanguage.AFRIKAANS.code}+${TesseractLanguage.ENGLISH.code}"
                hasAfr -> TesseractLanguage.AFRIKAANS.code
                hasEng -> TesseractLanguage.ENGLISH.code
                else -> ""
            }
            cleanCode == "en" || cleanCode == "eng" -> when {
                hasEng && hasAfr -> "${TesseractLanguage.ENGLISH.code}+${TesseractLanguage.AFRIKAANS.code}"
                hasEng -> TesseractLanguage.ENGLISH.code
                hasAfr -> TesseractLanguage.AFRIKAANS.code
                else -> ""
            }
            else -> {
                // Any language without its own Tesseract file uses the English file when available.
                when {
                    hasEng -> TesseractLanguage.ENGLISH.code
                    hasAfr -> TesseractLanguage.AFRIKAANS.code
                    else -> ""
                }
            }
        }
    }

    fun refreshState(context: Context): TesseractDownloadUiState {
        val currentMap = _uiState.value.languages
        val updated = TesseractLanguage.entries.associateWith { lang ->
            val existing = currentMap[lang]
            val file = getTrainedDataFile(context, lang)
            val exists = file.exists() && file.isFile && file.length() > 0L
            TesseractLangUiState(
                language = lang,
                isDownloaded = exists,
                downloadedBytes = if (exists) file.length() else 0L,
                isDownloading = existing?.isDownloading == true,
                bytesDownloaded = existing?.bytesDownloaded ?: 0L,
                totalBytes = existing?.totalBytes ?: lang.approxSizeBytes,
                errorMessage = if (exists) null else existing?.errorMessage
            )
        }
        val nextState = TesseractDownloadUiState(updated)
        _uiState.value = nextState
        return nextState
    }

    fun startDownload(context: Context, language: TesseractLanguage) {
        val appContext = context.applicationContext
        if (activeJobs[language]?.isActive == true) return
        cancelledFlags[language] = false
        val job = scope.launch {
            downloadLanguageSync(appContext, language)
        }
        activeJobs[language] = job
    }

    fun startDownloadDefaultPack(context: Context) {
        val appContext = context.applicationContext
        TesseractLanguage.entries.forEach { lang ->
            if (!isLanguageDownloaded(appContext, lang)) {
                startDownload(appContext, lang)
            }
        }
    }

    fun cancelDownload(context: Context, language: TesseractLanguage) {
        val appContext = context.applicationContext
        cancelledFlags[language] = true
        activeCalls.remove(language)?.let { call ->
            runCatching { call.cancel() }
        }
        activeJobs.remove(language)?.cancel()
        val tempFile = File(getTessdataDir(appContext), "${language.code}.traineddata.part")
        if (tempFile.exists()) {
            runCatching { tempFile.delete() }
        }
        updateLangState(language) { prev ->
            prev.copy(
                isDownloading = false,
                bytesDownloaded = 0L,
                errorMessage = null
            )
        }
        refreshState(appContext)
    }

    fun removeLanguage(context: Context, language: TesseractLanguage) {
        val appContext = context.applicationContext
        cancelDownload(appContext, language)
        val file = getTrainedDataFile(appContext, language)
        if (file.exists()) {
            runCatching { file.delete() }
        }
        val tempFile = File(getTessdataDir(appContext), "${language.code}.traineddata.part")
        if (tempFile.exists()) {
            runCatching { tempFile.delete() }
        }
        updateLangState(language) { prev ->
            prev.copy(
                isDownloaded = false,
                downloadedBytes = 0L,
                isDownloading = false,
                bytesDownloaded = 0L,
                errorMessage = null
            )
        }
        refreshState(appContext)
    }

    /**
     * Synchronous download used by [startDownload] and directly testable in JVM tests.
     */
    fun downloadLanguageSync(context: Context, language: TesseractLanguage): Boolean {
        val appContext = context.applicationContext
        cancelledFlags[language] = false

        val wifiOnly = AiKeyStoreManager.isWifiOnly(appContext)
        if (!isNetworkAllowed(appContext, wifiOnly)) {
            updateLangState(language) { prev ->
                prev.copy(
                    isDownloading = false,
                    bytesDownloaded = 0L,
                    errorMessage = if (wifiOnly) {
                        "Download failed. Retry (Wi-Fi only is on)."
                    } else {
                        "Download failed. Retry"
                    }
                )
            }
            return false
        }

        val tessDir = getTessdataDir(appContext)
        if (!tessDir.exists()) {
            tessDir.mkdirs()
        }
        val targetFile = getTrainedDataFile(appContext, language)
        val partFile = File(tessDir, "${language.code}.traineddata.part")
        if (partFile.exists()) {
            runCatching { partFile.delete() }
        }

        updateLangState(language) { prev ->
            prev.copy(
                isDownloading = true,
                bytesDownloaded = 0L,
                totalBytes = language.approxSizeBytes,
                errorMessage = null
            )
        }

        val base = (baseUrlOverride ?: OFFICIAL_TESSDATA_FAST_BASE_URL).let {
            if (it.endsWith("/")) it else "$it/"
        }
        val request = Request.Builder()
            .url(base + language.defaultPathSegment)
            .get()
            .build()

        var call: Call? = null
        return try {
            call = httpClient.newCall(request)
            activeCalls[language] = call
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code}")
                }
                val body = response.body ?: throw IllegalStateException("Empty body")
                val expectedLength = body.contentLength()
                if (expectedLength <= 0L) {
                    throw IllegalStateException("Missing server Content-Length")
                }

                updateLangState(language) { prev ->
                    prev.copy(totalBytes = expectedLength)
                }

                var totalRead = 0L
                val buffer = ByteArray(16 * 1024)
                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            if (cancelledFlags[language] == true) {
                                throw CancellationException("Download cancelled")
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            totalRead += read
                            updateLangState(language) { prev ->
                                prev.copy(bytesDownloaded = totalRead, totalBytes = expectedLength)
                            }
                        }
                        output.flush()
                    }
                }

                if (cancelledFlags[language] == true) {
                    throw CancellationException("Download cancelled")
                }

                if (totalRead != expectedLength || partFile.length() != expectedLength) {
                    runCatching { partFile.delete() }
                    if (targetFile.exists()) {
                        runCatching { targetFile.delete() }
                    }
                    throw IllegalStateException("Size mismatch ($totalRead != $expectedLength)")
                }

                if (targetFile.exists()) {
                    runCatching { targetFile.delete() }
                }
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }
                if (!targetFile.exists() || targetFile.length() != expectedLength) {
                    runCatching { targetFile.delete() }
                    throw IllegalStateException("Final file size verification failed")
                }

                updateLangState(language) { prev ->
                    prev.copy(
                        isDownloaded = true,
                        downloadedBytes = targetFile.length(),
                        isDownloading = false,
                        bytesDownloaded = targetFile.length(),
                        totalBytes = targetFile.length(),
                        errorMessage = null
                    )
                }
                refreshState(appContext)
                true
            }
        } catch (ce: CancellationException) {
            runCatching { partFile.delete() }
            updateLangState(language) { prev ->
                prev.copy(
                    isDownloading = false,
                    bytesDownloaded = 0L,
                    errorMessage = null
                )
            }
            refreshState(appContext)
            false
        } catch (t: Throwable) {
            Log.w(TAG, "Failed downloading ${language.code} traineddata: ${t.message}")
            runCatching { partFile.delete() }
            val wasCancelled = cancelledFlags[language] == true
            updateLangState(language) { prev ->
                prev.copy(
                    isDownloading = false,
                    bytesDownloaded = 0L,
                    errorMessage = if (wasCancelled) null else "Download failed. Retry"
                )
            }
            refreshState(appContext)
            false
        } finally {
            activeCalls.remove(language)
            activeJobs.remove(language)
        }
    }

    /**
     * Runs Tesseract OCR on [bitmap] using any downloaded language files in `filesDir/tessdata`.
     * Executes one page at a time under [ocrLock] so native memory stays bounded.
     */
    fun recognizeBitmap(
        context: Context,
        bitmap: Bitmap,
        languageCode: String? = null
    ): List<OcrRawLine> {
        val appContext = context.applicationContext
        val langSpec = resolveLanguageSpecForPaper(appContext, languageCode)
        if (langSpec.isBlank()) return emptyList()
        if (bitmap.width <= 0 || bitmap.height <= 0) return emptyList()

        return synchronized(ocrLock) {
            val api = TessBaseAPI()
            try {
                val dataParentPath = appContext.filesDir.absolutePath
                val initialized = api.init(dataParentPath, langSpec)
                if (!initialized) {
                    Log.w(TAG, "TessBaseAPI.init failed for languages=$langSpec")
                    return@synchronized emptyList()
                }
                api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
                api.setImage(bitmap)
                // Trigger recognition before iterating layout lines.
                api.getUTF8Text()

                val pageHeight = bitmap.height.toFloat().coerceAtLeast(1f)
                val pageWidth = bitmap.width.toFloat().coerceAtLeast(1f)
                val out = mutableListOf<OcrRawLine>()
                val iterator = api.resultIterator
                if (iterator != null) {
                    try {
                        iterator.begin()
                        val level = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE
                        do {
                            val rawText = runCatching { iterator.getUTF8Text(level) }.getOrNull()
                            val cleanText = rawText
                                ?.replace('\n', ' ')
                                ?.replace('\r', ' ')
                                ?.replace(Regex("""\s+"""), " ")
                                ?.trim()
                                .orEmpty()
                            if (cleanText.isNotEmpty()) {
                                val rect = runCatching { iterator.getBoundingRect(level) }.getOrNull()
                                val topFrac = ((rect?.top?.toFloat() ?: 0f) / pageHeight).coerceIn(0f, 1f)
                                val bottomFrac = ((rect?.bottom?.toFloat() ?: pageHeight) / pageHeight)
                                    .coerceIn(topFrac, 1f)
                                val leftFrac = ((rect?.left?.toFloat() ?: 0f) / pageWidth).coerceIn(0f, 1f)
                                val rightFrac = ((rect?.right?.toFloat() ?: pageWidth) / pageWidth)
                                    .coerceIn(leftFrac, 1f)
                                out.add(
                                    OcrRawLine(
                                        text = cleanText,
                                        left = leftFrac,
                                        top = topFrac,
                                        right = rightFrac,
                                        bottom = bottomFrac
                                    )
                                )
                            }
                        } while (iterator.next(level))
                    } finally {
                        runCatching { iterator.delete() }
                    }
                }
                out.sortedWith(compareBy({ it.top }, { it.left }))
            } catch (t: Throwable) {
                Log.w(TAG, "Tesseract recognition failed: ${t.message}")
                emptyList()
            } finally {
                runCatching { api.recycle() }
            }
        }
    }

    private fun isNetworkAllowed(context: Context, wifiOnly: Boolean): Boolean {
        networkCheckOverride?.let { return it(context, wifiOnly) }
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        if (!wifiOnly) return true
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            !cm.isActiveNetworkMetered
    }

    private fun updateLangState(
        language: TesseractLanguage,
        transform: (TesseractLangUiState) -> TesseractLangUiState
    ) {
        val current = _uiState.value.languages.toMutableMap()
        val existing = current[language] ?: TesseractLangUiState(language = language)
        current[language] = transform(existing)
        _uiState.value = TesseractDownloadUiState(current)
    }

    fun formatBytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 0.1) {
            String.format(java.util.Locale.US, "%.1f MB", mb)
        } else {
            val kb = (bytes / 1024.0).coerceAtLeast(1.0)
            String.format(java.util.Locale.US, "%.0f KB", kb)
        }
    }
}
