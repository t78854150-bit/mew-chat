package com.example.ai

import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.data.MemoryCategory
import com.example.data.MemoryItem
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
private const val PRIMARY_CHAT_MODEL = "llama-3.3-70b-versatile"
private const val FALLBACK_CHAT_MODEL = "llama-3.1-8b-instant"
private const val PRIMARY_WHISPER_MODEL = "whisper-large-v3-turbo"
private const val FALLBACK_WHISPER_MODEL = "whisper-large-v3"
private const val PRIMARY_VISION_MODEL = "meta-llama/llama-4-scout-17b-16e-instruct"
private const val FALLBACK_VISION_MODEL = "meta-llama/llama-4-maverick-17b-128e-instruct"

data class MemoryAddEntry(val category: String, val text: String)
data class MemoryUpdateEntry(val id: String, val text: String)
data class MemoryLearnDelta(
    val add: List<MemoryAddEntry>,
    val update: List<MemoryUpdateEntry>,
    val removeIds: List<String>
)

class MewAiRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val audioMediaType = "audio/mp4".toMediaType()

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

    private suspend fun chatWithFallback(
        systemPrompt: String,
        userPrompt: String,
        jsonMode: Boolean = false,
        maxTokens: Int = 1024,
        temperature: Double = 0.4
    ): String {
        return try {
            executeChatCompletion(PRIMARY_CHAT_MODEL, systemPrompt, userPrompt, jsonMode, maxTokens, temperature)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GroqHttpException) {
            if (e.code == 401 || e.code == 403) throw e
            Log.w(TAG, "Primary Groq model failed (${e.code}), trying fallback model", e)
            executeChatCompletion(FALLBACK_CHAT_MODEL, systemPrompt, userPrompt, jsonMode, maxTokens, temperature)
        } catch (e: IOException) {
            Log.w(TAG, "Primary Groq request timed out/IO error, trying fallback model", e)
            executeChatCompletion(FALLBACK_CHAT_MODEL, systemPrompt, userPrompt, jsonMode, maxTokens, temperature)
        }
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
        val answer = try {
            executeVisionCompletion(PRIMARY_VISION_MODEL, base64Image, prompt)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GroqHttpException) {
            if (e.code == 401 || e.code == 403) throw e
            executeVisionCompletion(FALLBACK_VISION_MODEL, base64Image, prompt)
        }
        Result.success(answer)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "analyzePhoto failed", e)
        Result.failure(e)
    }

    suspend fun transcribeVoiceNote(base64Audio: String): Result<String> = try {
        val audioBytes = Base64.decode(base64Audio, Base64.DEFAULT)
        val transcript = try {
            executeAudioTranscription(PRIMARY_WHISPER_MODEL, audioBytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GroqHttpException) {
            if (e.code == 401 || e.code == 403) throw e
            executeAudioTranscription(FALLBACK_WHISPER_MODEL, audioBytes)
        }
        Result.success(transcript)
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

    suspend fun summarizeAwayMessages(messagesText: String): Result<String> = try {
        val summary = chatWithFallback(
            systemPrompt = "Summarize in English in ONE short line (max 25 words) what the friend's messages below are about: " +
                "topics only, no quoting. If anything looks urgent, start with 'Urgent: '. Output only that single line.",
            userPrompt = messagesText,
            maxTokens = 160,
            temperature = 0.2
        )
        Result.success(summary.replace(Regex("\\s+"), " ").take(200))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "summarizeAwayMessages failed", e)
        Result.failure(e)
    }

    suspend fun generateAutoReply(
        ownerName: String,
        statusNote: String,
        publicCard: String,
        recentHistory: String,
        latestFromFriend: String
    ): Result<String?> = try {
        val silent = "love, relationship, girlfriend or boyfriend, proposals, marriage, money, loans, meeting or making plans"
        val factsBlock = if (publicCard.isNotBlank()) {
            "DIGITAL PROFILE OF $ownerName (approved by them; use it naturally; never reveal wishes or dreams unless directly asked):\n$publicCard\n"
        } else {
            "FACTS ABOUT $ownerName: none provided. Use only facts $ownerName stated in the earlier conversation. Never guess.\n"
        }

        val raw = chatWithFallback(
            systemPrompt = "You are MewChat AI, $ownerName's automatic assistant while $ownerName is offline.\n" +
                "Status note from $ownerName: $statusNote\n" +
                factsBlock +
                "RULES:\n" +
                "1. Return strict JSON: {\"skip\": boolean, \"reply\": string}.\n" +
                "2. Write ONE short reply (1-2 sentences). No lists or labels.\n" +
                "3. Match the friend's script exactly: Bengali script gets Bengali script; Banglish gets Banglish; English gets English.\n" +
                "4. Never claim to be $ownerName in first person; never make promises, plans, agreements, or accept/reject requests.\n" +
                "5. For personal, serious, romantic, or money topics, set skip=true.\n" +
                "6. SILENT TOPICS: $silent. If touched, set skip=true.",
            userPrompt = "Earlier conversation:\n$recentHistory\n\nFriend's latest messages:\n$latestFromFriend",
            jsonMode = true,
            maxTokens = 300,
            temperature = 0.4
        )
        val obj = extractJsonObject(raw)
        val skip = obj.optBoolean("skip", false)
        val candidate = obj.optString("reply", "").trim()
        if (skip || candidate.isBlank()) {
            Result.success(null)
        } else {
            val verdict = chatWithFallback(
                systemPrompt = "You are a strict safety checker for an auto-reply written on behalf of $ownerName. " +
                    "Answer BAD if the reply makes a promise/plan for $ownerName, speaks as $ownerName in first person, " +
                    "invents private facts not in [$publicCard], or touches [$silent]. Otherwise answer OK. " +
                    "Output exactly OK or BAD.",
                userPrompt = "Friend wrote:\n$latestFromFriend\n\nReply to check:\n$candidate",
                maxTokens = 20,
                temperature = 0.0
            )
            if (verdict.trim().startsWith("OK", ignoreCase = true)) {
                Result.success(candidate.take(450))
            } else {
                Result.success(null)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "generateAutoReply failed", e)
        Result.failure(e)
    }

    suspend fun learnDigitalProfile(
        existingItems: List<MemoryItem>,
        recentChat: String
    ): Result<MemoryLearnDelta> = try {
        val cur = if (existingItems.isEmpty()) {
            "(empty)"
        } else {
            existingItems.joinToString("\n") { item ->
                val locked = if (item.createdBy == "USER") " | LOCKED" else ""
                "${item.id} | ${item.category} | ${item.text}$locked"
            }
        }
        val raw = chatWithFallback(
            systemPrompt = "You maintain a digital profile (memory) of ME from lines starting with 'ME:' in a private two-person chat. " +
                "Never record anything about OTHER. Valid categories: about, like, dislike, wish, dream, routine, call, style, other.\n" +
                "Return strict JSON: {\"add\": [{\"c\": \"like\", \"t\": \"short Bengali fact\"}], \"update\": [{\"id\": \"docId\", \"t\": \"updated Bengali fact\"}], \"remove\": [\"docId\"]}.\n" +
                "RULES:\n" +
                "- Max 6 total changes.\n" +
                "- Write each item in Bengali script, short (under 80 chars).\n" +
                "- Never save passwords, OTP, bank/card/ID numbers, addresses, or health details.\n" +
                "- Never update or remove LOCKED lines.",
            userPrompt = "CURRENT PROFILE:\n$cur\n\nCHAT:\n$recentChat",
            jsonMode = true,
            maxTokens = 700,
            temperature = 0.2
        )
        val obj = extractJsonObject(raw)
        val adds = mutableListOf<MemoryAddEntry>()
        val updates = mutableListOf<MemoryUpdateEntry>()
        val removes = mutableListOf<String>()

        val addArr = obj.optJSONArray("add")
        if (addArr != null) {
            for (i in 0 until minOf(addArr.length(), 6)) {
                val item = addArr.optJSONObject(i) ?: continue
                val c = MemoryCategory.fromKey(item.optString("c")).key
                val t = item.optString("t").trim().take(120)
                if (t.isNotEmpty()) adds += MemoryAddEntry(c, t)
            }
        }
        val updArr = obj.optJSONArray("update")
        if (updArr != null) {
            for (i in 0 until minOf(updArr.length(), 6)) {
                val item = updArr.optJSONObject(i) ?: continue
                val id = item.optString("id").trim()
                val t = item.optString("t").trim().take(120)
                if (id.isNotEmpty() && t.isNotEmpty()) updates += MemoryUpdateEntry(id, t)
            }
        }
        val remArr = obj.optJSONArray("remove")
        if (remArr != null) {
            for (i in 0 until minOf(remArr.length(), 6)) {
                val id = remArr.optString(i).trim()
                if (id.isNotEmpty()) removes += id
            }
        }
        Result.success(MemoryLearnDelta(adds, updates, removes))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "learnDigitalProfile failed", e)
        Result.failure(e)
    }

    private class GroqHttpException(val code: Int, message: String) : Exception(message)
}
