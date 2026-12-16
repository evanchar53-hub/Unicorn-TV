package com.unicorntv.iptv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.JsonReader
import android.util.JsonToken
import android.util.Xml
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs

private const val DEFAULT_OMDB_API_KEY = "b199483a"

private val UnicornMidnightBg = Brush.horizontalGradient(
    colors = listOf(Color(0xFF0A061A), Color(0xFF16103A), Color(0xFF0E1B3D))
)
private val UnicornCardSurface = Color(0xCC131434)
private val UnicornElevatedSurface = Color(0xE61C1B47)
private val UnicornCyanAccent = Color(0xFF22D3EE)
private val UnicornMagentaAccent = Color(0xFFE879F9)
private val UnicornGoldAccent = Color(0xFFFACC15)

data class PlaylistProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "My IPTV Playlist",
    val m3uUrl: String = "",
    val xtreamHost: String = "",
    val xtreamUser: String = "",
    val xtreamPass: String = "",
    val epgUrl: String = "",
    val updateOnStartup: Boolean = true,
    val autoDailyUpdate: Boolean = true,
    val dailyUpdateHour: Int = 4,
    val lastUpdatedMs: Long = 0L
)

data class IptvConfig(
    val playlists: List<PlaylistProfile> = emptyList(),
    val activePlaylistId: String = "",
    val imdbApiKey: String = DEFAULT_OMDB_API_KEY,
    val playIntroOnStart: Boolean = true,
    val autoPlayNextEpisode: Boolean = true,
    val maxHeightPx: Int = 720,
    val bufferSeconds: Int = 25,
    val maxResolutionLabel: String = "1080p",
    val lowLatencyMode: Boolean = false
) {
    val activePlaylist: PlaylistProfile?
        get() = playlists.firstOrNull { it.id == activePlaylistId } ?: playlists.firstOrNull()
}

enum class MediaKind { LIVE, MOVIE, SERIES, DVR }

data class MediaEntry(
    val id: String,
    val name: String,
    val category: String,
    val streamUrl: String,
    val epgId: String = "",
    val logoUrl: String = "",
    val kind: MediaKind = MediaKind.LIVE,
    val plot: String = "",
    val seriesBaseName: String = "",
    val episodeKey: String = ""
)

data class SeriesEpisode(
    val id: String,
    val season: Int,
    val episodeNum: Int,
    val title: String,
    val streamUrl: String,
    val plot: String = "",
    val duration: String = ""
)

data class EpgSlot(
    val title: String,
    val desc: String = "",
    val startMs: Long,
    val stopMs: Long
)

data class ScheduledRecording(
    val id: String = UUID.randomUUID().toString(),
    val channelName: String,
    val programTitle: String,
    val streamUrl: String,
    val startMs: Long,
    val durationMinutes: Int = 60
)

data class DvrRecordingItem(
    val title: String,
    val channelName: String,
    val filePath: String,
    val sizeMb: Long,
    val recordedAtMs: Long
)

data class ImDbMetadata(
    val imdbId: String = "",
    val title: String = "",
    val year: String = "",
    val rated: String = "",
    val rating: String = "",
    val genre: String = "",
    val runtime: String = "",
    val director: String = "",
    val actors: String = "",
    val plot: String = "",
    val posterUrl: String = ""
)

data class LoadedCatalog(
    val live: List<MediaEntry> = emptyList(),
    val movies: List<MediaEntry> = emptyList(),
    val series: List<MediaEntry> = emptyList(),
    val epgTimeline: Map<String, List<EpgSlot>> = emptyMap(),
    val error: String? = null
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            UnicornTvApp()
        }
    }
}

private fun loadFavoriteChannelIds(context: Context): Set<String> {
    val prefs = context.getSharedPreferences("unicorn_tv_prefs", Context.MODE_PRIVATE)
    return prefs.getStringSet("favorite_channel_ids", emptySet())?.toSet() ?: emptySet()
}

private fun saveFavoriteChannelIds(context: Context, ids: Set<String>) {
    val prefs = context.getSharedPreferences("unicorn_tv_prefs", Context.MODE_PRIVATE)
    prefs.edit().putStringSet("favorite_channel_ids", ids).apply()
}

private fun loadCustomMediaLists(context: Context): Map<String, Set<String>> {
    val prefs = context.getSharedPreferences("unicorn_tv_prefs", Context.MODE_PRIVATE)
    val raw = prefs.getString("custom_media_lists_json", "") ?: ""
    val base = mutableMapOf<String, MutableSet<String>>("Favorites" to mutableSetOf())
    if (raw.isNotBlank()) {
        runCatching {
            val root = JSONObject(raw)
            val keys = root.keys()
            while (keys.hasNext()) {
                val listName = keys.next()
                val arr = root.optJSONArray(listName) ?: continue
                val set = base.getOrPut(listName) { mutableSetOf() }
                for (i in 0 until arr.length()) {
                    val itemKey = arr.optString(i, "")
                    if (itemKey.isNotBlank()) set.add(itemKey)
                }
            }
        }
    }
    return base.mapValues { it.value.toSet() }
}

private fun saveCustomMediaLists(context: Context, lists: Map<String, Set<String>>) {
    val prefs = context.getSharedPreferences("unicorn_tv_prefs", Context.MODE_PRIVATE)
    val root = JSONObject()
    lists.forEach { (listName, itemsSet) ->
        val arr = JSONArray()
        itemsSet.forEach { arr.put(it) }
        root.put(listName, arr)
    }
    prefs.edit().putString("custom_media_lists_json", root.toString()).apply()
}

private fun mediaKeyFor(entry: MediaEntry): String = "${entry.kind.name}:${entry.id}:${entry.name}"

private fun loadWatchedEpisodeIds(context: Context): Set<String> {
    val prefs = context.getSharedPreferences("unicorn_tv_prefs", Context.MODE_PRIVATE)
    return prefs.getStringSet("watched_episode_ids", emptySet())?.toSet() ?: emptySet()
}

private fun saveWatchedEpisodeIds(context: Context, ids: Set<String>) {
    val prefs = context.getSharedPreferences("unicorn_tv_prefs", Context.MODE_PRIVATE)
    prefs.edit().putStringSet("watched_episode_ids", ids).apply()
}

private fun loadEpisodeProgressMap(context: Context): Map<String, Float> {
    val prefs = context.getSharedPreferences("unicorn_tv_prefs", Context.MODE_PRIVATE)
    val raw = prefs.getString("episode_progress_json", "") ?: ""
    if (raw.isBlank()) return emptyMap()
    return runCatching {
        val obj = JSONObject(raw)
        val out = mutableMapOf<String, Float>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = obj.optDouble(k, 0.0).toFloat().coerceIn(0f, 1f)
        }
        out
    }.getOrDefault(emptyMap())
}

private fun saveEpisodeProgressMap(context: Context, map: Map<String, Float>) {
    val prefs = context.getSharedPreferences("unicorn_tv_prefs", Context.MODE_PRIVATE)
    val obj = JSONObject()
    map.forEach { (k, v) ->
        if (v > 0f) obj.put(k, v.coerceIn(0f, 1f).toDouble())
    }
    prefs.edit().putString("episode_progress_json", obj.toString()).apply()
}

private fun loadEpisodePositionMap(context: Context): Map<String, Long> {
    val prefs = context.getSharedPreferences("unicorn_tv_prefs", Context.MODE_PRIVATE)
    val raw = prefs.getString("episode_position_ms_json", "") ?: ""
    if (raw.isBlank()) return emptyMap()
    return runCatching {
        val obj = JSONObject(raw)
        val out = mutableMapOf<String, Long>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = obj.optLong(k, 0L).coerceAtLeast(0L)
        }
        out
    }.getOrDefault(emptyMap())
}

private fun saveEpisodePositionMap(context: Context, map: Map<String, Long>) {
    val prefs = context.getSharedPreferences("unicorn_tv_prefs", Context.MODE_PRIVATE)
    val obj = JSONObject()
    map.forEach { (k, v) ->
        if (v > 0L) obj.put(k, v.coerceAtLeast(0L))
    }
    prefs.edit().putString("episode_position_ms_json", obj.toString()).apply()
}

private fun parsePlaylistsJson(raw: String): List<PlaylistProfile> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        val out = mutableListOf<PlaylistProfile>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                PlaylistProfile(
                    id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                    name = o.optString("name", "Playlist ${i + 1}"),
                    m3uUrl = o.optString("m3uUrl", ""),
                    xtreamHost = o.optString("xtreamHost", ""),
                    xtreamUser = o.optString("xtreamUser", ""),
                    xtreamPass = o.optString("xtreamPass", ""),
                    epgUrl = o.optString("epgUrl", ""),
                    updateOnStartup = o.optBoolean("updateOnStartup", true),
                    autoDailyUpdate = o.optBoolean("autoDailyUpdate", true),
                    dailyUpdateHour = o.optInt("dailyUpdateHour", 4).coerceIn(0, 23),
                    lastUpdatedMs = o.optLong("lastUpdatedMs", 0L)
                )
            )
        }
        out
    }.getOrDefault(emptyList())
}

private fun serializePlaylistsJson(list: List<PlaylistProfile>): String {
    val arr = JSONArray()
    list.forEach { p ->
        arr.put(
            JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("m3uUrl", p.m3uUrl)
                put("xtreamHost", p.xtreamHost)
                put("xtreamUser", p.xtreamUser)
                put("xtreamPass", p.xtreamPass)
                put("epgUrl", p.epgUrl)
                put("updateOnStartup", p.updateOnStartup)
                put("autoDailyUpdate", p.autoDailyUpdate)
                put("dailyUpdateHour", p.dailyUpdateHour)
                put("lastUpdatedMs", p.lastUpdatedMs)
            }
        )
    }
    return arr.toString()
}

private fun loadConfig(context: Context): IptvConfig {
    val prefs = context.getSharedPreferences("unicorn_tv_prefs", Context.MODE_PRIVATE)
    var playlists = parsePlaylistsJson(prefs.getString("playlists_json", "") ?: "")
    var activeId = prefs.getString("active_playlist_id", "") ?: ""

    if (playlists.isEmpty()) {
        val legacyM3u = prefs.getString("m3u_url", "") ?: ""
        val legacyHost = prefs.getString("xtream_host", "") ?: ""
        val legacyUser = prefs.getString("xtream_user", "") ?: ""
        val legacyPass = prefs.getString("xtream_pass", "") ?: ""
        val legacyEpg = prefs.getString("epg_url", "") ?: ""
        if (legacyM3u.isNotBlank() || legacyHost.isNotBlank()) {
            val migrated = PlaylistProfile(
                name = "Unicorn TV Main",
                m3uUrl = legacyM3u,
                xtreamHost = legacyHost,
                xtreamUser = legacyUser,
                xtreamPass = legacyPass,
                epgUrl = legacyEpg,
                updateOnStartup = true,
                autoDailyUpdate = true,
                dailyUpdateHour = 4
            )
            playlists = listOf(migrated)
            activeId = migrated.id
        }
    }

    if (activeId.isBlank() && playlists.isNotEmpty()) {
        activeId = playlists.first().id
    }

    val savedKey = prefs.getString("imdb_api_key", "")?.trim().orEmpty()

    return IptvConfig(
        playlists = playlists,
        activePlaylistId = activeId,
        imdbApiKey = savedKey.ifEmpty { DEFAULT_OMDB_API_KEY },
        playIntroOnStart = prefs.getBoolean("play_intro", true),
        autoPlayNextEpisode = prefs.getBoolean("auto_play_next_episode", true),
        maxHeightPx = prefs.getInt("max_height_px", 720),
        bufferSeconds = prefs.getInt("buffer_seconds", 25),
        maxResolutionLabel = prefs.getString("max_resolution_label", "1080p") ?: "1080p",
        lowLatencyMode = prefs.getBoolean("low_latency_mode", false)
    )
}

private fun saveConfig(context: Context, config: IptvConfig) {
    val prefs = context.getSharedPreferences("unicorn_tv_prefs", Context.MODE_PRIVATE)
    prefs.edit()
        .putString("playlists_json", serializePlaylistsJson(config.playlists))
        .putString("active_playlist_id", config.activePlaylistId)
        .putString("imdb_api_key", config.imdbApiKey.trim().ifEmpty { DEFAULT_OMDB_API_KEY })
        .putBoolean("play_intro", config.playIntroOnStart)
        .putBoolean("auto_play_next_episode", config.autoPlayNextEpisode)
        .putInt("max_height_px", config.maxHeightPx)
        .putInt("buffer_seconds", config.bufferSeconds)
        .putString("max_resolution_label", config.maxResolutionLabel)
        .putBoolean("low_latency_mode", config.lowLatencyMode)
        .apply()
}

private fun getDvrDir(context: Context): File {
    val base = context.getExternalFilesDir("dvr_recordings") ?: File(context.filesDir, "dvr_recordings")
    if (!base.exists()) base.mkdirs()
    return base
}

private fun listSavedRecordings(context: Context): List<DvrRecordingItem> {
    val dir = getDvrDir(context)
    val files = dir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }.orEmpty()
    return files.map { file ->
        val cleanBase = file.nameWithoutExtension
        val parts = cleanBase.split("___", limit = 2)
        val chName = parts.getOrNull(0)?.replace('_', ' ') ?: "Live TV"
        val title = parts.getOrNull(1)?.replace('_', ' ') ?: cleanBase
        DvrRecordingItem(
            title = title,
            channelName = chName,
            filePath = file.absolutePath,
            sizeMb = (file.length() / (1024L * 1024L)).coerceAtLeast(0L),
            recordedAtMs = file.lastModified()
        )
    }
}

private fun isDailyUpdateDue(profile: PlaylistProfile, nowMs: Long = System.currentTimeMillis()): Boolean {
    if (!profile.autoDailyUpdate) return false
    val cal = Calendar.getInstance().apply {
        timeInMillis = nowMs
        set(Calendar.HOUR_OF_DAY, profile.dailyUpdateHour.coerceIn(0, 23))
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    var scheduledMs = cal.timeInMillis
    if (scheduledMs > nowMs) {
        scheduledMs -= 24L * 3600_000L
    }
    return profile.lastUpdatedMs < scheduledMs
}

private fun openHttpConnection(urlStr: String, connectTimeoutMs: Int = 20000, readTimeoutMs: Int = 90000): HttpURLConnection {
    return (URL(urlStr).openConnection() as HttpURLConnection).apply {
        connectTimeout = connectTimeoutMs
        readTimeout = readTimeoutMs
        requestMethod = "GET"
        setRequestProperty("User-Agent", "UnicornTV/2.0 (AndroidTV)")
        setRequestProperty("Accept-Encoding", "identity")
    }
}

private fun httpGetSmallText(urlStr: String, timeoutMs: Int = 20000): String {
    val conn = openHttpConnection(urlStr, timeoutMs, timeoutMs)
    return try {
        val code = conn.responseCode
        if (code !in 200..299) throw IllegalStateException("HTTP $code")
        BufferedReader(InputStreamReader(BufferedInputStream(conn.inputStream, 32768), Charsets.UTF_8)).use {
            it.readText()
        }
    } finally {
        conn.disconnect()
    }
}

private suspend fun fetchImageBitmap(urlStr: String): ImageBitmap? = withContext(Dispatchers.IO) {
    val trimmed = urlStr.trim()
    if (trimmed.isEmpty() || trimmed == "N/A" || !trimmed.startsWith("http")) return@withContext null
    runCatching {
        val conn = openHttpConnection(trimmed, connectTimeoutMs = 7000, readTimeoutMs = 10000)
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            BufferedInputStream(conn.inputStream, 32768).use { input ->
                val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
                BitmapFactory.decodeStream(input, null, opts)?.asImageBitmap()
            }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}

private fun streamXtreamItems(
    urlStr: String,
    catMap: Map<String, String>,
    kind: MediaKind,
    base: String,
    user: String,
    pass: String,
    outList: MutableList<MediaEntry>
) {
    val conn = openHttpConnection(urlStr, connectTimeoutMs = 20000, readTimeoutMs = 120000)
    try {
        val code = conn.responseCode
        if (code !in 200..299) throw IllegalStateException("HTTP $code")
        val reader = JsonReader(InputStreamReader(BufferedInputStream(conn.inputStream, 6
