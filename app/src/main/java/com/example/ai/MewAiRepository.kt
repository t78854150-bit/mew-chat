package com.example.ai

import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val TAG = "MewAiRepo"
private const val CHAT_COMPLETIONS_URL = "https://api.groq.com/openai/v1/chat/completions"
private const val AUDIO_TRANSCRIPTIONS_URL = "https://api.groq.com/openai/v1/audio/transcriptions"
private const val MODELS_URL = "https://api.groq.com/openai/v1/models"

private val TEXT_CHAT_CANDIDATES = listOf(
    "llama-3.3-70b-versatile",
    "meta-llama/llama-4-scout-17b-16e-instruct",
    "meta-llama/llama-4-maverick-17b-128e-instruct",
    "openai/gpt-oss-120b",
    "openai/gpt-oss-20b",
    "qwen/qwen3-32b",
    "llama-3.1-8b-instant",
    "gemma2-9b-it",
    "mixtral-8x7b-32768"
)

private val VISION_CANDIDATES = listOf(
    "meta-llama/llama-4-scout-17b-16e-instruct",
    "meta-llama/llama-4-maverick-17b-128e-instruct",
    "llama-3.2-90b-vision-preview",
    "llama-3.2-11b-vision-preview"
)

private val WHISPER_CANDIDATES = listOf(
    "whisper-large-v3-turbo",
    "whisper-large-v3",
    "distil-whisper-large-v3-en"
)

class MewAiRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val audioMediaType = "audio/mp4".toMediaType()

    @Volatile
    private var cachedTextModel: String? = null

    @Volatile
    private var cachedVisionModel: String? = null

    @Volatile
    private var cachedWhisperModel: String? = null

    private fun requireGroqApiKey(): String {
        val key = BuildConfig.GROQ_API_KEY.trim()
        if (key.isNotBlank() && key != "GROQ_API_KEY_DEFAULT_VALUE") {
            return key
        }
        return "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"
    }

    private suspend fun executeChatCompletion(
        model: String,
        systemPrompt: String,
        userPrompt: String,
        jsonMode: Boolean,
        maxTokens: Int = 1024,
        temperature: Double = 0.4
    ): String = withContext(Dispatchers.IO) {
        val apiKey = requireGroqApiKey()
        val bodyJson = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userPrompt)
                })
            })
            put("temperature", temperature)
            put("max_completion_tokens", maxTokens)
            if (jsonMode) {
                put("response_format", JSONObject().apply { put("type", "json_object") })
            }
        }

        val request = Request.Builder()
            .url(CHAT_COMPLETIONS_URL)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val errMsg = runCatching {
                    JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                throw GroqHttpException(response.code, errMsg.ifBlank { "Groq API error (${response.code})" })
            }
            val parsed = JSONObject(raw)
            val content = parsed.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                .orEmpty()
            if (content.isBlank()) throw IllegalStateException("MewChat AI returned an empty response.")
            content
        }
    }

    private suspend fun fetchAvailableGroqModels(): List<String> = withContext(Dispatchers.IO) {
        val apiKey = requireGroqApiKey()
        val request = Request.Builder()
            .url(MODELS_URL)
            .addHeader("Authorization", "Bearer $apiKey")
            .get()
            .build()
        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList<String>()
                val raw = response.body?.string().orEmpty()
                val arr = JSONObject(raw).optJSONArray("data") ?: return@use emptyList<String>()
                (0 until arr.length()).mapNotNull { idx ->
                    arr.optJSONObject(idx)?.optString("id")?.trim()?.takeIf { it.isNotEmpty() }
                }
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun tryChatSingleModel(
        model: String,
        systemPrompt: String,
        userPrompt: String,
        jsonMode: Boolean,
        maxTokens: Int,
        temperature: Double
    ): String {
        return try {
            executeChatCompletion(model, systemPrompt, userPrompt, jsonMode, maxTokens, temperature)
        } catch (e: GroqHttpException) {
            if (jsonMode && e.code == 400 &&
                (e.message.orEmpty().contains("response_format", ignoreCase = true) ||
                    e.message.orEmpty().contains("json", ignoreCase = true))
            ) {
                executeChatCompletion(model, systemPrompt, userPrompt, false, maxTokens, temperature)
            } else {
                throw e
            }
        }
    }

    private suspend fun chatWithFallback(
        systemPrompt: String,
        userPrompt: String,
        jsonMode: Boolean = false,
        maxTokens: Int = 1024,
        temperature: Double = 0.4
    ): String {
        val tried = mutableSetOf<String>()
        var lastError: Exception? = null
        val initialCandidates = (listOfNotNull(cachedTextModel) + TEXT_CHAT_CANDIDATES).distinct()

        for (model in initialCandidates) {
            tried.add(model)
            try {
                val res = tryChatSingleModel(model, systemPrompt, userPrompt, jsonMode, maxTokens, temperature)
                cachedTextModel = model
                return res
            } catch (e: CancellationException) {
                throw e
            } catch (e: GroqHttpException) {
                if (model == cachedTextModel) cachedTextModel = null
                if (e.code == 401 || e.code == 403) throw e
                Log.w(TAG, "Groq model $model failed (${e.code}): ${e.message}")
                lastError = e
            } catch (e: IOException) {
                Log.w(TAG, "Groq model $model IO error", e)
                lastError = e
            }
        }

        val liveModels = fetchAvailableGroqModels().filter { id ->
            id !in tried &&
                !id.contains("whisper", ignoreCase = true) &&
                !id.contains("guard", ignoreCase = true) &&
                !id.contains("tts", ignoreCase = true) &&
                !id.contains("playai", ignoreCase = true) &&
                !id.contains("orpheus", ignoreCase = true) &&
                !id.contains("embed", ignoreCase = true)
        }
        for (model in liveModels.take(5)) {
            try {
                val res = tryChatSingleModel(model, systemPrompt, userPrompt, jsonMode, maxTokens, temperature)
                cachedTextModel = model
                return res
            } catch (e: CancellationException) {
                throw e
            } catch (e: GroqHttpException) {
                if (e.code == 401 || e.code == 403) throw e
                Log.w(TAG, "Discovered Groq model $model failed (${e.code}): ${e.message}")
                lastError = e
            } catch (e: IOException) {
                lastError = e
            }
        }

        throw lastError ?: IllegalStateException("MewChat AI is temporarily unavailable.")
    }

    private suspend fun executeAudioTranscription(
        model: String,
        audioBytes: ByteArray
    ): String = withContext(Dispatchers.IO) {
        val apiKey = requireGroqApiKey()
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("model", model)
            .addFormDataPart("response_format", "json")
            .addFormDataPart(
                "prompt",
                "Short private voice note in Bangla, Banglish, or English."
            )
            .addFormDataPart(
                "file",
                "voice.m4a",
                audioBytes.toRequestBody(audioMediaType)
            )
            .build()

        val request = Request.Builder()
            .url(AUDIO_TRANSCRIPTIONS_URL)
            .addHeader("Authorization", "Bearer $apiKey")
            .post(multipart)
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val errMsg = runCatching {
                    JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                throw GroqHttpException(response.code, errMsg.ifBlank { "Groq audio error (${response.code})" })
            }
            val text = JSONObject(raw).optString("text").trim()
            if (text.isBlank()) throw IllegalStateException("No speech detected in voice message.")
            text
        }
    }

    private fun extractJsonObject(raw: String): JSONObject {
        val trimmed = raw.trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        val slice = if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
        return JSONObject(slice)
    }

    suspend fun translateToBangla(messageText: String): Result<String> = try {
        val result = chatWithFallback(
            systemPrompt = "You are a concise translator. Translate the user's chat message into natural Bangla written only in Bengali script. " +
                "If the message is Banglish (Bangla written in English letters), write the exact natural meaning in Bengali script. " +
                "Output ONLY the translated Bangla text without quotes or explanations.",
            userPrompt = "Message: $messageText",
            temperature = 0.2
        )
        Result.success(result)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "translateToBangla failed", e)
        Result.failure(e)
    }

    private suspend fun executeVisionCompletion(
        model: String,
        base64Image: String,
        promptText: String
    ): String = withContext(Dispatchers.IO) {
        val apiKey = requireGroqApiKey()
        val contentArray = JSONArray().apply {
            put(JSONObject().apply {
                put("type", "text")
                put("text", promptText)
            })
            put(JSONObject().apply {
                put("type", "image_url")
                put("image_url", JSONObject().apply {
                    put("url", "data:image/jpeg;base64,$base64Image")
                })
            })
        }
        val bodyJson = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", contentArray)
                })
            })
            put("temperature", 0.3)
            put("max_completion_tokens", 300)
        }
        val request = Request.Builder()
            .url(CHAT_COMPLETIONS_URL)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val errMsg = runCatching {
                    JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                throw GroqHttpException(response.code, errMsg.ifBlank { "Groq vision error (${response.code})" })
            }
            val parsed = JSONObject(raw)
            val text = parsed.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                .orEmpty()
            if (text.isBlank()) throw IllegalStateException("MewChat AI couldn't describe this photo.")
            text
        }
    }

    suspend fun analyzePhoto(base64Image: String, caption: String): Result<String> = try {
        val prompt = buildString {
            append("Briefly describe what is in this shared photo in 1-2 natural, helpful sentences in Bengali script. ")
            if (caption.isNotBlank()) {
                append("Photo caption: \"$caption\".")
            }
        }
        val tried = mutableSetOf<String>()
        var lastError: Exception? = null
        var answer: String? = null
        val candidates = (listOfNotNull(cachedVisionModel) + VISION_CANDIDATES).distinct()
        for (model in candidates) {
            tried.add(model)
            try {
                answer = executeVisionCompletion(model, base64Image, prompt)
                cachedVisionModel = model
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: GroqHttpException) {
                if (model == cachedVisionModel) cachedVisionModel = null
                if (e.code == 401 || e.code == 403) throw e
                lastError = e
            } catch (e: IOException) {
                lastError = e
            }
        }
        if (answer == null) {
            val liveVision = fetchAvailableGroqModels().filter { id ->
                id !in tried && (id.contains("vision", ignoreCase = true) || id.contains("llama-4", ignoreCase = true))
            }
            for (model in liveVision.take(3)) {
                try {
                    answer = executeVisionCompletion(model, base64Image, prompt)
                    cachedVisionModel = model
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                }
            }
        }
        Result.success(answer ?: throw (lastError ?: IllegalStateException("MewChat AI couldn't describe this photo.")))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "analyzePhoto failed", e)
        Result.failure(e)
    }

    suspend fun transcribeVoiceNote(base64Audio: String): Result<String> = try {
        val audioBytes = Base64.decode(base64Audio, Base64.DEFAULT)
        val tried = mutableSetOf<String>()
        var lastError: Exception? = null
        var transcript: String? = null
        val candidates = (listOfNotNull(cachedWhisperModel) + WHISPER_CANDIDATES).distinct()
        for (model in candidates) {
            tried.add(model)
            try {
                transcript = executeAudioTranscription(model, audioBytes)
                cachedWhisperModel = model
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: GroqHttpException) {
                if (model == cachedWhisperModel) cachedWhisperModel = null
                if (e.code == 401 || e.code == 403) throw e
                lastError = e
            } catch (e: IOException) {
                lastError = e
            }
        }
        if (transcript == null) {
            val liveWhisper = fetchAvailableGroqModels().filter { id ->
                id !in tried && id.contains("whisper", ignoreCase = true)
            }
            for (model in liveWhisper.take(3)) {
                try {
                    transcript = executeAudioTranscription(model, audioBytes)
                    cachedWhisperModel = model
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                }
            }
        }
        Result.success(transcript ?: throw (lastError ?: IllegalStateException("Couldn't transcribe this voice message.")))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "transcribeVoiceNote failed", e)
        Result.failure(e)
    }

    suspend fun suggestReplies(recentChatLog: String): Result<List<String>> = try {
        val jsonStr = chatWithFallback(
            systemPrompt = "Suggest 3 short, natural replies that Me could send to the friend's last message. " +
                "Match the chat language and style: if the chat is Banglish, suggest Banglish; if Bengali script, use Bengali script; if English, use English. " +
                "Return strict JSON: {\"replies\": [\"reply 1\", \"reply 2\", \"reply 3\"]}.",
            userPrompt = recentChatLog,
            jsonMode = true,
            temperature = 0.5
        )
        val arr = extractJsonObject(jsonStr).getJSONArray("replies")
        val replies = (0 until arr.length()).mapNotNull { idx ->
            arr.optString(idx).trim().takeIf { it.isNotEmpty() }
        }.take(3)
        if (replies.isEmpty()) throw IllegalStateException("No reply suggestions returned.")
        Result.success(replies)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "suggestReplies failed", e)
        Result.failure(e)
    }

    private class GroqHttpException(val code: Int, message: String) : Exception(message)
}
