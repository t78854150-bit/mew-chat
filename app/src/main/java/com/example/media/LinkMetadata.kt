package com.example.media

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.text.Html
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class LinkPreviewData(
    val url: String,
    val title: String,
    val description: String,
    val domain: String,
    val isVideo: Boolean,
    val thumbBase64: String
) {
    fun toJson(): String = JSONObject().apply {
        put("url", url)
        put("title", title)
        put("description", description)
        put("domain", domain)
        put("isVideo", isVideo)
        put("thumbBase64", thumbBase64)
    }.toString()

    companion object {
        fun fromJson(raw: String?): LinkPreviewData? {
            if (raw.isNullOrBlank()) return null
            val trimmed = raw.trim()
            if (!trimmed.startsWith("{")) return null
            return try {
                val obj = JSONObject(trimmed)
                val url = obj.optString("url").trim()
                if (url.isBlank()) return null
                LinkPreviewData(
                    url = url,
                    title = obj.optString("title").trim(),
                    description = obj.optString("description").trim(),
                    domain = obj.optString("domain").trim().ifBlank { LinkUtils.extractCleanDomain(url) },
                    isVideo = obj.optBoolean("isVideo", false) || LinkUtils.isVideoOrReelUrl(url),
                    thumbBase64 = obj.optString("thumbBase64")
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

data class DetectedUrlSpan(
    val rawText: String,
    val normalizedUrl: String,
    val start: Int,
    val endExclusive: Int
)

object LinkUtils {

    private val URL_REGEX = Regex(
        """((?:https?://|www\.)[^\s<>"'\]\)]+|(?:[a-zA-Z0-9-]+\.)?(?:youtube\.com|youtu\.be|facebook\.com|fb\.watch|instagram\.com|tiktok\.com|vm\.tiktok\.com|vt\.tiktok\.com)/[^\s<>"'\]\)]+)""",
        RegexOption.IGNORE_CASE
    )

    private val TRAILING_PUNCT = charArrayOf('.', ',', '!', '?', ';', ':', ')', ']', '"', '\'')

    fun extractUrlsWithRanges(text: String): List<DetectedUrlSpan> {
        if (text.isBlank()) return emptyList()
        return URL_REGEX.findAll(text).mapNotNull { match ->
            var raw = match.value
            var end = match.range.last + 1
            while (raw.isNotEmpty() && raw.last() in TRAILING_PUNCT) {
                raw = raw.dropLast(1)
                end--
            }
            if (raw.isBlank()) return@mapNotNull null
            val normalized = normalizeUrl(raw)
            DetectedUrlSpan(
                rawText = raw,
                normalizedUrl = normalized,
                start = match.range.first,
                endExclusive = end
            )
        }.toList()
    }

    fun extractFirstUrl(text: String): String? =
        extractUrlsWithRanges(text).firstOrNull()?.normalizedUrl

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    fun extractCleanDomain(url: String): String {
        return try {
            val host = URI(normalizeUrl(url)).host.orEmpty().lowercase()
            host.removePrefix("www.").removePrefix("m.").removePrefix("l.")
        } catch (_: Exception) {
            ""
        }
    }

    fun isVideoOrReelUrl(url: String): Boolean {
        val normalized = normalizeUrl(url).lowercase()
        val domain = extractCleanDomain(normalized)
        val path = try {
            URI(normalized).path.orEmpty().lowercase()
        } catch (_: Exception) {
            ""
        }
        val query = try {
            URI(normalized).rawQuery.orEmpty().lowercase()
        } catch (_: Exception) {
            ""
        }

        return when {
            domain == "youtu.be" || domain.endsWith("youtube.com") -> {
                path.contains("/watch") ||
                    path.contains("/shorts") ||
                    path.contains("/live") ||
                    path.contains("/embed") ||
                    query.contains("v=") ||
                    domain == "youtu.be"
            }

            domain == "fb.watch" || domain.endsWith("facebook.com") -> {
                path.contains("/reel") ||
                    path.contains("/watch") ||
                    path.contains("/videos") ||
                    path.contains("/share/r") ||
                    path.contains("/share/v") ||
                    query.contains("v=")
            }

            domain.endsWith("instagram.com") -> {
                path.contains("/reel") ||
                    path.contains("/tv") ||
                    path.contains("/share/reel")
            }

            domain.endsWith("tiktok.com") -> true
            domain.endsWith("vimeo.com") -> true
            domain.endsWith("dailymotion.com") || domain == "dai.ly" -> true
            domain.endsWith("twitch.tv") -> true
            (domain == "x.com" || domain == "twitter.com") && path.contains("/video") -> true
            else -> false
        }
    }

    fun extractYouTubeVideoId(url: String): String? {
        return try {
            val uri = URI(normalizeUrl(url))
            val host = uri.host.orEmpty().lowercase().removePrefix("www.").removePrefix("m.")
            val path = uri.path.orEmpty()
            if (host == "youtu.be") {
                return path.trim('/').substringBefore('/').takeIf { it.isNotBlank() }
            }
            if (host.endsWith("youtube.com")) {
                uri.rawQuery.orEmpty().split("&").forEach { param ->
                    if (param.startsWith("v=")) {
                        val id = param.substringAfter("v=").substringBefore("&")
                        if (id.isNotBlank()) return id
                    }
                }
                val segments = path.trim('/').split('/')
                val markerIdx = segments.indexOfFirst { it in setOf("shorts", "embed", "live", "v") }
                if (markerIdx >= 0 && markerIdx + 1 < segments.size) {
                    return segments[markerIdx + 1].takeIf { it.isNotBlank() }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    fun openSmartChatLink(
        context: Context,
        rawUrl: String,
        isVideoHint: Boolean = false,
        onOpenInAppBrowser: (String) -> Unit
    ) {
        val url = normalizeUrl(rawUrl)
        val shouldOpenNativeApp = isVideoHint || isVideoOrReelUrl(url)
        if (shouldOpenNativeApp) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Fall back to in-app browser below
            } catch (_: Exception) {
                // Fall back to in-app browser below
            }
        }
        onOpenInAppBrowser(url)
    }
}

object LinkMetadataFetcher {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    private const val CRAWLER_UA =
        "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)"

    suspend fun fetchLinkPreview(rawUrl: String): LinkPreviewData? = withContext(Dispatchers.IO) {
        val url = LinkUtils.normalizeUrl(rawUrl)
        val domain = LinkUtils.extractCleanDomain(url)
        val urlSaysVideo = LinkUtils.isVideoOrReelUrl(url)

        val ytId = LinkUtils.extractYouTubeVideoId(url)
        if (ytId != null) {
            val oembed = fetchYouTubeOEmbed(url)
            val htmlMeta = fetchHtmlMeta(url, BROWSER_UA)
            val title = oembed?.first?.takeIf { it.isNotBlank() }
                ?: htmlMeta?.title?.takeIf { it.isNotBlank() }
                ?: "YouTube Video"
            val desc = htmlMeta?.description?.takeIf { it.isNotBlank() }
                ?: oembed?.second?.takeIf { it.isNotBlank() }.orEmpty()
            val thumbCandidates = listOfNotNull(
                oembed?.third,
                htmlMeta?.imageUrl,
                "https://img.youtube.com/vi/$ytId/hqdefault.jpg"
            )
            val thumbB64 = downloadFirstValidThumb(thumbCandidates, url)
            return@withContext LinkPreviewData(
                url = url,
                title = title,
                description = desc,
                domain = domain.ifBlank { "youtube.com" },
                isVideo = true,
                thumbBase64 = thumbB64
            )
        }

        // Social platforms and general pages: try crawler UA first for social links (FB/IG often block mobile UA)
        val isSocial = domain.endsWith("facebook.com") ||
            domain == "fb.watch" ||
            domain.endsWith("instagram.com") ||
            domain.endsWith("tiktok.com")

        val primaryMeta = fetchHtmlMeta(url, if (isSocial) CRAWLER_UA else BROWSER_UA)
        val fallbackMeta = if (primaryMeta == null || primaryMeta.title.isBlank() || primaryMeta.imageUrl.isBlank()) {
            fetchHtmlMeta(url, if (isSocial) BROWSER_UA else CRAWLER_UA)
        } else {
            null
        }

        val title = sequenceOf(primaryMeta?.title, fallbackMeta?.title)
            .mapNotNull { it?.trim() }
            .firstOrNull { it.isNotBlank() && !isGenericLoginTitle(it) }
            ?: defaultTitleForDomain(domain, urlSaysVideo)

        val description = sequenceOf(primaryMeta?.description, fallbackMeta?.description)
            .mapNotNull { it?.trim() }
            .firstOrNull { it.isNotBlank() }
            .orEmpty()

        val imageCandidates = listOfNotNull(
            primaryMeta?.imageUrl?.takeIf { it.isNotBlank() },
            fallbackMeta?.imageUrl?.takeIf { it.isNotBlank() }
        ).distinct()

        val thumbB64 = downloadFirstValidThumb(imageCandidates, url)
        val isVideo = urlSaysVideo || (primaryMeta?.hasVideo == true) || (fallbackMeta?.hasVideo == true)

        LinkPreviewData(
            url = url,
            title = title,
            description = description,
            domain = domain.ifBlank { "link" },
            isVideo = isVideo,
            thumbBase64 = thumbB64
        )
    }

    private fun fetchYouTubeOEmbed(url: String): Triple<String, String, String>? {
        return try {
            val encoded = URLEncoder.encode(url, "UTF-8")
            val endpoint = "https://www.youtube.com/oembed?url=$encoded&format=json"
            val req = Request.Builder()
                .url(endpoint)
                .header("User-Agent", BROWSER_UA)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val obj = JSONObject(body)
                Triple(
                    obj.optString("title").trim(),
                    obj.optString("author_name").trim(),
                    obj.optString("thumbnail_url").trim()
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private data class HtmlMeta(
        val title: String,
        val description: String,
        val imageUrl: String,
        val hasVideo: Boolean
    )

    private fun fetchHtmlMeta(url: String, userAgent: String): HtmlMeta? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9,bn;q=0.8")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                if (contentType.isNotBlank() && !contentType.contains("html") && !contentType.contains("xml")) {
                    return null
                }
                val stream = resp.body?.byteStream() ?: return null
                val buffer = ByteArray(180_000)
                var totalRead = 0
                while (totalRead < buffer.size) {
                    val read = stream.read(buffer, totalRead, buffer.size - totalRead)
                    if (read <= 0) break
                    totalRead += read
                }
                val html = String(buffer, 0, totalRead, Charsets.UTF_8)
                val finalUrl = resp.request.url.toString()

                val ogTitle = extractMetaContent(html, "og:title")
                    ?: extractMetaContent(html, "twitter:title")
                    ?: extractHtmlTitle(html)
                    ?: ""
                val ogDesc = extractMetaContent(html, "og:description")
                    ?: extractMetaContent(html, "twitter:description")
                    ?: extractMetaContent(html, "description")
                    ?: ""
                val rawImg = extractMetaContent(html, "og:image:secure_url")
                    ?: extractMetaContent(html, "og:image")
                    ?: extractMetaContent(html, "twitter:image:src")
                    ?: extractMetaContent(html, "twitter:image")
                    ?: ""
                val resolvedImg = resolveUrl(finalUrl, rawImg)
                val ogType = extractMetaContent(html, "og:type").orEmpty().lowercase()
                val ogVideo = extractMetaContent(html, "og:video")
                    ?: extractMetaContent(html, "og:video:url")

                HtmlMeta(
                    title = decodeHtmlEntities(ogTitle).take(180),
                    description = decodeHtmlEntities(ogDesc).take(260),
                    imageUrl = resolvedImg,
                    hasVideo = ogType.startsWith("video") || !ogVideo.isNullOrBlank()
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun downloadFirstValidThumb(candidates: List<String>, pageUrl: String): String {
        for (candidate in candidates) {
            val resolved = resolveUrl(pageUrl, candidate)
            if (resolved.isBlank()) continue
            val encoded = downloadAndCompressThumb(resolved)
            if (encoded.isNotBlank()) return encoded
        }
        return ""
    }

    private suspend fun downloadAndCompressThumb(imageUrl: String): String {
        return try {
            val req = Request.Builder()
                .url(imageUrl)
                .header("User-Agent", BROWSER_UA)
                .build()
            val bytes = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                resp.body?.bytes()
            } ?: return ""
            if (bytes.isEmpty() || bytes.size > 6_000_000) return ""

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return ""

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 1200 || bounds.outHeight / sampleSize > 1200) {
                sampleSize *= 2
            }
            val bmp = BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sampleSize }
            ) ?: return ""

            val encoded = MediaUtils.compressBitmapToBase64(
                bitmap = bmp,
                maxDimension = 720,
                maxBytes = 90_000,
                startQuality = 80
            )
            bmp.recycle()
            encoded
        } catch (_: Exception) {
            ""
        }
    }

    private val META_TAG_REGEX = Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val ATTR_REGEX = Regex("""([a-zA-Z0-9:_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
    private val TITLE_TAG_REGEX = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    private fun extractMetaContent(html: String, key: String): String? {
        for (tag in META_TAG_REGEX.findAll(html)) {
            val attrs = mutableMapOf<String, String>()
            for (attr in ATTR_REGEX.findAll(tag.value)) {
                val name = attr.groupValues[1].lowercase()
                val value = attr.groupValues[2].ifEmpty { attr.groupValues[3] }.ifEmpty { attr.groupValues[4] }
                attrs[name] = value
            }
            val prop = attrs["property"]?.lowercase()
            val name = attrs["name"]?.lowercase()
            if (prop == key.lowercase() || name == key.lowercase()) {
                val content = attrs["content"]?.trim()
                if (!content.isNullOrBlank()) return content
            }
        }
        return null
    }

    private fun extractHtmlTitle(html: String): String? =
        TITLE_TAG_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim()

    private fun decodeHtmlEntities(raw: String): String {
        if (raw.isBlank()) return ""
        return Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY)
            .toString()
            .replace('\u00A0', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun resolveUrl(baseUrl: String, candidate: String): String {
        val clean = decodeHtmlEntities(candidate).trim()
        if (clean.isBlank()) return ""
        return try {
            URL(URL(baseUrl), clean).toString()
        } catch (_: Exception) {
            clean
        }
    }

    private fun isGenericLoginTitle(title: String): Boolean {
        val lower = title.lowercase().trim()
        return lower == "log in or sign up to view" ||
            lower == "log into facebook" ||
            lower == "facebook" ||
            lower == "instagram" ||
            lower == "login • instagram"
    }

    private fun defaultTitleForDomain(domain: String, isVideo: Boolean): String = when {
        domain.endsWith("youtube.com") || domain == "youtu.be" -> "YouTube Video"
        domain.endsWith("facebook.com") || domain == "fb.watch" ->
            if (isVideo) "Facebook Video / Reel" else "Facebook Post"
        domain.endsWith("instagram.com") ->
            if (isVideo) "Instagram Reel" else "Instagram Post"
        domain.endsWith("tiktok.com") -> "TikTok Video"
        domain.isNotBlank() -> domain
        else -> "Shared Link"
    }
}
