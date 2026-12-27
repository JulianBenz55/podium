package app.podiumpodcasts.podium.api.youtube

import app.podiumpodcasts.podium.api.model.PodcastPreviewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Searches public YouTube channel results. This deliberately does not resolve or
 * play media streams: a channel's public Atom feed is used as its discovery URL.
 */
class YouTubePodcastClient(
    private val httpClient: HttpClient = HttpClient(OkHttp) {
        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
            connectTimeoutMillis = 10_000
            socketTimeoutMillis = 15_000
        }
    }
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun close() = httpClient.close()

    suspend fun search(
        query: String,
        countryCode: String
    ): List<PodcastPreviewModel> {
        val country = countryCode.uppercase().ifBlank { "US" }
        val payload = buildJsonObject {
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", "WEB")
                    put("clientVersion", CLIENT_VERSION)
                    put("hl", "en")
                    put("gl", country)
                })
            })
            put("query", "$query podcast")
            // YouTube search filter: channels only.
            put("params", CHANNEL_FILTER)
        }

        val response = httpClient.post(SEARCH_URL) {
            header("Content-Type", "application/json")
            header("Origin", "https://www.youtube.com")
            header("Referer", "https://www.youtube.com/")
            header("X-YouTube-Client-Name", "1")
            header("X-YouTube-Client-Version", CLIENT_VERSION)
            setBody(payload.toString())
        }
        if (response.status.value !in 200..299) {
            throw IllegalStateException("YouTube-Suche fehlgeschlagen (HTTP ${response.status.value}).")
        }
        val root = json.parseToJsonElement(response.bodyAsText())
        return root.findObjects("channelRenderer")
            .mapNotNull { wrapper ->
                val channel = wrapper["channelRenderer"] as? JsonObject ?: return@mapNotNull null
                val channelId = channel.navigationBrowseId() ?: return@mapNotNull null
                val title = channel.textValue("title").ifBlank { return@mapNotNull null }
                val author = channel.textValue("subscriberCountText")
                    .ifBlank { "YouTube-Kanal" }
                val thumbnail = channel.thumbnailUrl()
                PodcastPreviewModel(
                    fetchUrl = "https://www.youtube.com/feeds/videos.xml?channel_id=$channelId",
                    link = "https://www.youtube.com/channel/$channelId",
                    title = title,
                    description = "YouTube-Podcast-Kanal · Folgen werden in YouTube geöffnet.",
                    author = author,
                    imageUrl = thumbnail,
                    languageCode = country.lowercase()
                )
            }
            .distinctBy { it.fetchUrl }
            .take(MAX_RESULTS)
    }

    private fun JsonObject.navigationBrowseId(): String? {
        val navigation = this["navigationEndpoint"] as? JsonObject ?: return null
        val browse = navigation["browseEndpoint"] as? JsonObject ?: return null
        return browse["browseId"]?.toString()?.trim('"')
    }

    private fun JsonObject.textValue(key: String): String {
        val value = this[key] as? JsonObject ?: return ""
        value["simpleText"]?.let { return it.toString().trim('"') }
        val runs = value["runs"] as? JsonArray ?: return ""
        return runs.firstOrNull()?.let { run ->
            (run as? JsonObject)?.get("text")?.toString()?.trim('"')
        }.orEmpty()
    }

    private fun JsonObject.thumbnailUrl(): String {
        val thumbnail = (this["thumbnail"] as? JsonObject)
            ?: (this["avatar"] as? JsonObject)
            ?: return ""
        val thumbnails = thumbnail["thumbnails"] as? JsonArray ?: return ""
        return thumbnails
            .mapNotNull { it as? JsonObject }
            .mapNotNull { item ->
                val url = item["url"]?.toString()?.trim('"')?.takeIf(String::isNotBlank)
                    ?: return@mapNotNull null
                val width = item["width"]?.toString()?.toIntOrNull() ?: 0
                val height = item["height"]?.toString()?.toIntOrNull() ?: 0
                Triple(url, width, height)
            }
            .maxByOrNull { it.second * it.third }
            ?.first
            .orEmpty()
    }

    private fun JsonElement.findObjects(key: String): List<JsonObject> = buildList {
        fun visit(element: JsonElement) {
            when (element) {
                is JsonObject -> {
                    if (element.containsKey(key)) add(element)
                    element.values.forEach(::visit)
                }
                is JsonArray -> element.forEach(::visit)
                else -> Unit
            }
        }
        visit(this@findObjects)
    }

    companion object {
        private const val SEARCH_URL = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false"
        private const val CLIENT_VERSION = "2.20260114.08.00"
        private const val CHANNEL_FILTER = "EgIQAg=="
        private const val MAX_RESULTS = 30
    }
}
