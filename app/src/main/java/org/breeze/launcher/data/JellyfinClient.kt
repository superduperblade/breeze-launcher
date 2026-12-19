package org.breeze.launcher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class JellyfinSession(
    val serverUrl: String,
    val userId: String,
    val accessToken: String,
)

data class MediaItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val overview: String,
    val primaryImageUrl: String,
    val backdropImageUrl: String,
    val progress: Float?,
    val positionMs: Long,
    val type: String,
)

class JellyfinClient(
    private val deviceId: String,
    private val clientVersion: String = "0.1.0",
) {
    suspend fun authenticate(serverUrl: String, username: String, password: String): Result<JellyfinSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = normalizeServerUrl(serverUrl)
                require(base.isNotEmpty()) { "Server URL is required" }
                require(username.isNotBlank()) { "Username is required" }
                require(password.isNotEmpty()) { "Password is required" }

                val conn = open("$base/Users/AuthenticateByName", "POST")
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                val body = JSONObject()
                    .put("Username", username.trim())
                    .put("Pw", password)
                    .toString()
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val text = readResponse(conn)
                val json = JSONObject(text)
                val token = json.optString("AccessToken")
                val userId = json.optJSONObject("User")?.optString("Id").orEmpty()
                if (token.isBlank() || userId.isBlank()) {
                    throw IOException("Unexpected response from Jellyfin server")
                }
                JellyfinSession(serverUrl = base, userId = userId, accessToken = token)
            }
        }

    suspend fun fetchResume(session: JellyfinSession): List<MediaItem> = withContext(Dispatchers.IO) {
        val url = "${session.serverUrl}/Users/${session.userId}/Items/Resume" +
            "?Limit=20&Recursive=true&IncludeItemTypes=Movie,Episode" +
            "&Fields=Overview,ProductionYear,SeriesName,ParentIndexNumber,IndexNumber,RunTimeTicks" +
            "&EnableImageTypes=Primary,Backdrop"
        val conn = open(url, "GET", session.accessToken)
        val text = readResponse(conn)
        parseItems(JSONObject(text).optJSONArray("Items"), session.serverUrl)
    }

    suspend fun fetchLatest(session: JellyfinSession): List<MediaItem> = withContext(Dispatchers.IO) {
        val url = "${session.serverUrl}/Users/${session.userId}/Items/Latest" +
            "?Limit=20&IncludeItemTypes=Movie,Series" +
            "&Fields=Overview,ProductionYear"
        val conn = open(url, "GET", session.accessToken)
        val text = readResponse(conn)
        val items = if (text.trimStart().startsWith("[")) JSONArray(text) else JSONObject(text).optJSONArray("Items")
        parseItems(items, session.serverUrl)
    }

    private fun open(url: String, method: String, token: String? = null): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("Authorization", authorizationHeader())
        if (token != null) conn.setRequestProperty("X-Emby-Token", token)
        return conn
    }

    private fun readResponse(conn: HttpURLConnection): String {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (code !in 200..299) {
            throw IOException("Jellyfin request failed (HTTP $code)")
        }
        return text
    }

    private fun parseItems(array: JSONArray?, serverUrl: String): List<MediaItem> {
        if (array == null) return emptyList()
        val out = ArrayList<MediaItem>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            parseItem(obj, serverUrl)?.let { out.add(it) }
        }
        return out
    }

    private fun parseItem(obj: JSONObject, serverUrl: String): MediaItem? {
        val id = obj.optString("Id")
        if (id.isBlank()) return null
        val type = obj.optString("Type")
        val name = obj.optString("Name", "Untitled")
        val series = obj.optString("SeriesName")
        val parentIndex = if (obj.has("ParentIndexNumber") && !obj.isNull("ParentIndexNumber")) {
            obj.optInt("ParentIndexNumber")
        } else {
            null
        }
        val episodeIndex = if (obj.has("IndexNumber") && !obj.isNull("IndexNumber")) {
            obj.optInt("IndexNumber")
        } else {
            null
        }
        val year = obj.optInt("ProductionYear", 0)
        val subtitle = when {
            type == "Episode" && series.isNotBlank() -> buildString {
                append(series)
                if (parentIndex != null && episodeIndex != null) {
                    append(String.format(Locale.US, " · S%02dE%02d", parentIndex, episodeIndex))
                }
            }
            year > 0 -> year.toString()
            type.isNotBlank() -> type
            else -> ""
        }

        val userData = obj.optJSONObject("UserData")
        val positionTicks = userData?.optLong("PlaybackPositionTicks", 0L) ?: 0L
        val runtimeTicks = obj.optLong("RunTimeTicks", 0L)
        val playedPercentage = userData?.optDouble("PlayedPercentage", 0.0) ?: 0.0
        val progress = when {
            playedPercentage > 0.0 && !playedPercentage.isNaN() ->
                (playedPercentage / 100.0).toFloat().coerceIn(0f, 1f)
            positionTicks > 0L && runtimeTicks > 0L ->
                (positionTicks.toDouble() / runtimeTicks.toDouble()).toFloat().coerceIn(0f, 1f)
            else -> null
        }

        val encodedId = java.net.URLEncoder.encode(id, "UTF-8")
        val primary = "$serverUrl/Items/$encodedId/Images/Primary?maxWidth=600&quality=85"
        val hasBackdrop = (obj.optJSONArray("BackdropImageTags")?.length() ?: 0) > 0
        val backdrop = if (hasBackdrop) {
            "$serverUrl/Items/$encodedId/Images/Backdrop/0?maxWidth=1600&quality=85"
        } else {
            primary
        }

        val positionMs = if (positionTicks > 0L) positionTicks / 10_000L else 0L

        return MediaItem(
            id = id,
            title = name,
            subtitle = subtitle,
            overview = obj.optString("Overview", ""),
            primaryImageUrl = primary,
            backdropImageUrl = backdrop,
            progress = progress,
            positionMs = positionMs,
            type = type,
        )
    }

    private fun authorizationHeader(): String =
        "MediaBrowser Client=\"Breeze OS\", Device=\"Raspberry Pi 5\", DeviceId=\"$deviceId\", Version=\"$clientVersion\""

    companion object {
        fun normalizeServerUrl(input: String): String {
            val trimmed = input.trim().trimEnd('/')
            if (trimmed.isEmpty()) return ""
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "http://$trimmed"
            }
        }
    }
}
