package eu.readcom.englishtutor.gemini

import android.util.Log
import eu.readcom.englishtutor.data.AnalyzedSessionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.Inet6Address
import java.util.concurrent.TimeUnit

/**
 * Po skončení jízdy vygeneruje strukturovaný Fluently-style rozbor (Session Summary).
 * - Používá IPv4-first DNS (prevence IPv6 timeoutů).
 * - Automaticky zjišťuje reálně dostupné Flash modely z /v1beta/models a upřednostňuje nejnovější (např. gemini-3.5-flash).
 * - Pro Gemini 3.x používá thinkingLevel=MINIMAL, pro 2.5 thinkingBudget=0, s automatickým fallbackem bez thinkingConfig.
 */
class GeminiSessionAnalyzer(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .dns(object : Dns {
            override fun lookup(hostname: String) =
                Dns.SYSTEM.lookup(hostname).sortedBy { it is Inet6Address }
        })
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()
) : SessionAnalyzerBackend {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    override suspend fun analyzeSession(
        apiKey: String,
        model: String,
        topic: String,
        transcript: String
    ): AnalyzedSessionResult = withContext(Dispatchers.IO) {
        if (transcript.isBlank()) {
            return@withContext AnalyzedSessionResult(
                fluencyScore = 0,
                grammarScore = 0,
                vocabularyScore = 0,
                summaryCz = "Lekce byla příliš krátká na vyhodnocení.",
                mistakes = emptyList(),
                weakWords = emptyList()
            )
        }

        val prompt = TutorPrompts.buildSummaryPrompt(topic, transcript)
        val discovered = discoverFlashModels(apiKey)

        // Sestavit pořadí kandidátů: uživatelský model (pokud není 'auto' a je v dostupných) -> nejnovější zjištěné Flash modely
        val configured = model.removePrefix("models/").trim()
        val candidates = LinkedHashSet<String>()
        if (configured.isNotBlank() && !configured.equals("auto", ignoreCase = true)) {
            // Pokud seznam z /v1beta/models existuje a zadaný model v něm není, přeskočit ho rovnou (prevence zbytečných 404)
            if (discovered.isEmpty() || configured in discovered) {
                candidates.add(configured)
            }
        }
        discovered.take(4).forEach { candidates.add(it) }
        if (candidates.isEmpty()) {
            candidates.add("gemini-3.5-flash")
            candidates.add("gemini-2.5-flash")
        }

        val errors = mutableListOf<String>()
        for (candidate in candidates) {
            val t0 = System.currentTimeMillis()
            val attempt = callWithThinkingFallback(apiKey, candidate, prompt)
            val elapsedSec = (System.currentTimeMillis() - t0) / 1000.0
            if (attempt.isSuccess) {
                Log.i(TAG, "Analysis succeeded on $candidate in ${"%.1f".format(elapsedSec)}s")
                val res = attempt.getOrThrow()
                val tag = "[$candidate • ${"%.1f".format(elapsedSec)}s]"
                return@withContext res.copy(
                    summaryCz = if (res.summaryCz.isBlank()) tag else "${res.summaryCz}\n$tag"
                )
            }
            val errMsg = attempt.exceptionOrNull()?.message ?: "neznámá chyba"
            Log.w(TAG, "Candidate $candidate failed after ${"%.1f".format(elapsedSec)}s: $errMsg")
            errors.add("$candidate (${"%.0f".format(elapsedSec)}s): $errMsg")
        }

        throw IllegalStateException("Všechny modely selhaly → ${errors.joinToString(" | ")}")
    }

    /** Diagnostický test přímo pro obrazovku Nastavení — vrací jak zprávu, tak klikací seznam modelů. */
    suspend fun testApiAndGetModels(apiKey: String): Pair<String, List<String>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext ("Nejdříve zadej API klíč." to emptyList())
        val t0 = System.currentTimeMillis()
        val models = discoverFlashModels(apiKey)
        val ms = System.currentTimeMillis() - t0
        if (models.isEmpty()) {
            "API neodpovědělo nebo nevrátilo žádné modely (${ms} ms). Zkontroluj klíč/síť." to emptyList()
        } else {
            "OK (${ms} ms). Nalezeno ${models.size} Flash modelů (kliknutím vyber nebo nech 'auto'):" to models.take(8)
        }
    }

    private fun callWithThinkingFallback(
        apiKey: String,
        cleanModel: String,
        prompt: String
    ): Result<AnalyzedSessionResult> {
        val fast = callGenerateContent(apiKey, cleanModel, prompt, useThinkingConfig = true)
        if (fast.isSuccess) return fast
        if (fast.exceptionOrNull() is BadRequestException) {
            Log.w(TAG, "Model $cleanModel rejected thinkingConfig, retrying without it...")
            return callGenerateContent(apiKey, cleanModel, prompt, useThinkingConfig = false)
        }
        return fast
    }

    private fun callGenerateContent(
        apiKey: String,
        cleanModel: String,
        prompt: String,
        useThinkingConfig: Boolean
    ): Result<AnalyzedSessionResult> {
        val url =
            "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent?key=$apiKey"

        val isGemini3 = cleanModel.startsWith("gemini-3")
        val bodyJson = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", prompt) })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("responseMimeType", "application/json")
                put("temperature", JsonPrimitive(0.2))
                put("maxOutputTokens", JsonPrimitive(1024))
                if (useThinkingConfig) {
                    put("thinkingConfig", buildJsonObject {
                        if (isGemini3) {
                            put("thinkingLevel", JsonPrimitive("MINIMAL"))
                        } else {
                            put("thinkingBudget", JsonPrimitive(0))
                        }
                    })
                }
            })
        }

        val request = Request.Builder()
            .url(url)
            .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (response.code == 404) {
                    return Result.failure(IllegalStateException("HTTP 404"))
                }
                if (response.code == 400) {
                    return Result.failure(BadRequestException("HTTP 400: ${rawBody.take(160)}"))
                }
                if (!response.isSuccessful) {
                    return Result.failure(IllegalStateException("HTTP ${response.code}"))
                }

                val root = json.parseToJsonElement(rawBody).jsonObject
                val parts = root["candidates"]?.jsonArray
                    ?.firstOrNull()?.jsonObject
                    ?.get("content")?.jsonObject
                    ?.get("parts")?.jsonArray

                // Vybrat poslední netriviální textovou část (přeskočit případný thought blok)
                val text = parts
                    ?.mapNotNull { el ->
                        val obj = el.jsonObject
                        val isThought = obj["thought"]?.jsonPrimitive?.contentOrNull == "true"
                        if (isThought) null else obj["text"]?.jsonPrimitive?.contentOrNull
                    }
                    ?.lastOrNull { it.isNotBlank() }
                    ?: return Result.failure(IllegalStateException("Prázdná odpověď"))

                val cleaned = text.trim()
                    .removePrefix("```json")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()
                Result.success(json.decodeFromString(AnalyzedSessionResult.serializer(), cleaned))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Načte dostupné Flash modely podporující generateContent a seřadí je od nejnovějších
     * (stabilní bez preview/exp mají přednost, vyšší verze jako 3.5 před 2.5).
     */
    private fun discoverFlashModels(apiKey: String): List<String> {
        return try {
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models?key=$apiKey")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                val models = json.parseToJsonElement(body).jsonObject["models"]?.jsonArray ?: return emptyList()
                models.mapNotNull { el ->
                    val obj = el.jsonObject
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/") ?: return@mapNotNull null
                    val methods = obj["supportedGenerationMethods"]?.jsonArray
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                        .orEmpty()
                    if ("generateContent" in methods) name else null
                }.filter {
                    it.contains("flash", ignoreCase = true) &&
                        !it.contains("tts", ignoreCase = true) &&
                        !it.contains("image", ignoreCase = true) &&
                        !it.contains("live", ignoreCase = true) &&
                        !it.contains("native-audio", ignoreCase = true) &&
                        !it.contains("thinking", ignoreCase = true)
                }.sortedWith(
                    compareByDescending<String> { !it.contains("preview") && !it.contains("exp") }
                        .thenByDescending { it }
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to discover models", e)
            emptyList()
        }
    }

    private class BadRequestException(message: String) : IllegalStateException(message)

    companion object {
        private const val TAG = "SessionAnalyzer"
    }
}
