package com.xaka.music

import android.content.ComponentName
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL

private val Purple = Color(0xFF9B5CFF)
private val Deep = Color(0xFF100D18)
private val Panel = Color(0xFF211A2D)
private val Muted = Color(0xFFAAA1B6)

data class Track(
    val id: Long,
    val name: String,
    val artist: String,
    val album: String,
    val artwork: String,
    val preview: String
)

class MainActivity : ComponentActivity() {
    private var controller by mutableStateOf<MediaController?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        future.addListener({ controller = future.get() }, MoreExecutors.directExecutor())
        setContent { XakaMusicApp(controller) }
    }

    override fun onDestroy() {
        controller?.release()
        super.onDestroy()
    }
}

@Composable
private fun XakaMusicApp(controller: MediaController?) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val preferences = remember { context.getSharedPreferences("xakamusic", android.content.Context.MODE_PRIVATE) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Track>>(emptyList()) }
    var favourites by remember { mutableStateOf(loadFavourites(preferences)) }
    var current by remember { mutableStateOf<Track?>(null) }
    var isPlaying by remember { mutableStateOf(controller?.isPlaying == true) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var showFavourites by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(favourites) { saveFavourites(preferences, favourites) }

    DisposableEffect(controller, results, favourites) {
        if (controller == null) return@DisposableEffect onDispose { }
        fun syncCurrent() {
            isPlaying = controller.isPlaying
            val id = controller.currentMediaItem?.mediaId?.toLongOrNull()
            if (id != null) current = (results + favourites.values).firstOrNull { it.id == id } ?: current
        }
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { syncCurrent() }
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onPlaybackStateChanged(playbackState: Int) { syncCurrent() }
        }
        controller.addListener(listener)
        syncCurrent()
        onDispose { controller.removeListener(listener) }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Purple, background = Deep, surface = Panel,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF21142F), Deep)))
                .statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(Purple), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.MusicNote, null, tint = Color.White)
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text("XakaMusic", fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                    Text("ТВОЯ МУЗЫКА • ТВОЙ РИТМ", fontSize = 9.sp, color = Muted, letterSpacing = 1.3.sp)
                }
                TextButton(onClick = { showFavourites = !showFavourites }) {
                    Icon(Icons.Default.Favorite, null, tint = Purple)
                    Spacer(Modifier.width(4.dp))
                    Text("Избранное", color = Color.White, fontSize = 12.sp)
                }
            }

            Text(if (showFavourites) "Избранное" else "Найди свой звук", fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text(if (showFavourites) "Сохранённые треки" else "Ищи исполнителей, альбомы и треки", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 15.dp))

            if (!showFavourites) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).padding(horizontal = 13.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Search, null, tint = Purple)
                    TextField(
                        value = query, onValueChange = { query = it },
                        modifier = Modifier.weight(1f), singleLine = true,
                        placeholder = { Text("Исполнитель или название", color = Muted) },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
                        )
                    )
                    Button(
                        onClick = {
                            if (query.isNotBlank()) scope.launch {
                                loading = true; error = ""
                                try { results = searchTracks(query) }
                                catch (_: Exception) { error = "Не удалось выполнить поиск. Проверь интернет." }
                                if (results.isEmpty() && error.isEmpty()) error = "Ничего не найдено."
                                loading = false
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Найти") }
                }
            }

            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp), color = Purple)
            if (error.isNotEmpty()) Text(error, color = Color(0xFFFF9B9B), modifier = Modifier.padding(top = 12.dp))
            val shown = if (showFavourites) favourites.values.toList() else results
            if (showFavourites && shown.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("Пока здесь пусто — добавь треки в избранное.", color = Muted)
                }
            } else {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(shown, key = { it.id }) { track ->
                        TrackRow(track, favourites.containsKey(track.id),
                            onFavourite = {
                                favourites = if (track.id in favourites) favourites - track.id
                                else favourites + (track.id to track)
                            },
                            onPlay = {
                                current = track
                                controller?.apply {
                                    val queue = (if (showFavourites) shown else results).filter { it.preview.isNotBlank() }
                                    val mediaItems = queue.map { item ->
                                        MediaItem.Builder().setMediaId(item.id.toString()).setUri(item.preview).setMediaMetadata(
                                            MediaMetadata.Builder().setTitle(item.name).setArtist(item.artist)
                                                .setArtworkUri(android.net.Uri.parse(item.artwork)).build()
                                        ).build()
                                    }
                                    setMediaItems(mediaItems)
                                    seekToDefaultPosition(queue.indexOf(track).coerceAtLeast(0))
                                    prepare()
                                    play()
                                }
                            })
                    }
                }
            }

            current?.let { track ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(track.artwork, null, Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(track.name, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(track.artist, color = Muted, fontSize = 12.sp, maxLines = 1)
                        Text("Предпрослушивание", color = Purple, fontSize = 10.sp)
                    }
                    IconButton(onClick = {
                        controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
                    }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Shuffle, null, tint = if (controller?.shuffleModeEnabled == true) Purple else Muted)
                    }
                    IconButton(onClick = { controller?.seekToPreviousMediaItem() }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.SkipPrevious, null)
                    }
                    IconButton(onClick = {
                        if (controller?.isPlaying == true) controller.pause() else controller?.play()
                    }, modifier = Modifier.size(40.dp).clip(CircleShape).background(Purple)) {
                        Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Color.White)
                    }
                    IconButton(onClick = { controller?.seekToNextMediaItem() }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.SkipNext, null)
                    }
                    IconButton(onClick = {
                        controller?.let {
                            it.repeatMode = if (it.repeatMode == Player.REPEAT_MODE_ALL) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ALL
                        }
                    }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Repeat, null, tint = if (controller?.repeatMode == Player.REPEAT_MODE_ALL) Purple else Muted)
                    }
                }
            }
            Text("Превью предоставляются музыкальным каталогом iTunes.", color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp))
        }
    }
}

private fun loadFavourites(preferences: android.content.SharedPreferences): Map<Long, Track> {
    val raw = preferences.getString("favourites", "[]") ?: "[]"
    return try {
        val array = JSONArray(raw)
        buildMap {
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val track = Track(
                    id = item.getLong("id"), name = item.getString("name"),
                    artist = item.getString("artist"), album = item.optString("album"),
                    artwork = item.optString("artwork"), preview = item.optString("preview")
                )
                put(track.id, track)
            }
        }
    } catch (_: Exception) { emptyMap() }
}

private fun saveFavourites(preferences: android.content.SharedPreferences, favourites: Map<Long, Track>) {
    val array = JSONArray()
    favourites.values.forEach { track ->
        array.put(JSONObject().put("id", track.id).put("name", track.name)
            .put("artist", track.artist).put("album", track.album)
            .put("artwork", track.artwork).put("preview", track.preview))
    }
    preferences.edit().putString("favourites", array.toString()).apply()
}

@Composable
private fun TrackRow(track: Track, favourite: Boolean, onFavourite: () -> Unit, onPlay: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).clickable(onClick = onPlay).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(track.artwork, null, Modifier.size(58.dp).clip(RoundedCornerShape(11.dp)))
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(track.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(track.artist, color = Muted, fontSize = 12.sp, maxLines = 1)
            Text(track.album, color = Muted, fontSize = 10.sp, maxLines = 1)
        }
        IconButton(onClick = onFavourite) {
            Icon(if (favourite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null, tint = Purple)
        }
        IconButton(onClick = onPlay, modifier = Modifier.size(40.dp).clip(CircleShape).background(Purple)) {
            Icon(Icons.Default.PlayArrow, null, tint = Color.White)
        }
    }
}

private suspend fun searchTracks(term: String): List<Track> = withContext(Dispatchers.IO) {
    val encoded = URLEncoder.encode(term, "UTF-8")
    val url = URL("https://itunes.apple.com/search?term=$encoded&entity=song&limit=35")
    val connection = (url.openConnection() as HttpURLConnection).apply {
        connectTimeout = 10000; readTimeout = 10000; requestMethod = "GET"
    }
    try {
        val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        val array = json.getJSONArray("results")
        buildList {
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val preview = item.optString("previewUrl")
                if (preview.isNotBlank()) add(Track(
                    id = item.optLong("trackId"),
                    name = item.optString("trackName", "Без названия"),
                    artist = item.optString("artistName", "Неизвестный исполнитель"),
                    album = item.optString("collectionName", ""),
                    artwork = item.optString("artworkUrl100").replace("100x100bb", "300x300bb"),
                    preview = preview
                ))
            }
        }
    } finally { connection.disconnect() }
}
