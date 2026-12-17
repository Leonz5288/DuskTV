package dev.dusk.tv

import android.content.*
import android.graphics.*
import android.media.MediaMetadata
import android.media.session.*
import android.service.notification.NotificationListenerService
import androidx.core.graphics.drawable.toBitmap
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

val Context.store by preferencesDataStore("dusk")
val wallKey = stringPreferencesKey("wall")
val favKey = stringPreferencesKey("favorites")
val hiddenKey = stringPreferencesKey("hidden")
const val spotify = "com.spotify.tv.android"
const val ifvod = "tv.ifvod.classic"
data class Entry(val pkg: String, val label: String, val intent: Intent, val icon: Bitmap)
fun Context.scan(): List<Entry> {
    val pm = packageManager
    return listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
        .flatMap { category ->
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            pm.queryIntentActivities(intent, 0).mapNotNull { r ->
                val info = r.activityInfo
                if (!info.exported || info.packageName == packageName) null else runCatching {
                    Entry(info.packageName, r.loadLabel(pm).toString(),
                        Intent(intent).setComponent(ComponentName(info.packageName, info.name))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
                        r.loadIcon(pm).toBitmap(96, 96))
                }.getOrNull()
            }
        }.distinctBy { it.pkg }.sortedBy { it.label }
}

data class Wall(val image: Bitmap, val glass: Bitmap)
fun Context.decodeWall(id: String): Wall {
    val source = if (id.startsWith("local-")) ImageDecoder.createSource(File(filesDir, id))
        else ImageDecoder.createSource(assets, "$id.jpg")
    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val size = info.size
        val scale = minOf(1f, 1920f / size.width, 1920f / size.height)
        decoder.setTargetSize(maxOf(1,(size.width*scale).toInt()), maxOf(1,(size.height*scale).toInt()))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    // A small texture gives every tile a filtered copy of its part of the wallpaper.
    val w = minOf(bitmap.width, bitmap.height * 16 / 9).coerceAtLeast(1)
    val h = minOf(bitmap.height, (w * 9 / 16).coerceAtLeast(1))
    val crop = Bitmap.createBitmap(bitmap,(bitmap.width-w)/2,(bitmap.height-h)/2,w,h)
    val small = Bitmap.createScaledBitmap(crop, 192, 108, true)
    val smooth = Bitmap.createBitmap(192,108,Bitmap.Config.ARGB_8888)
    val canvas = Canvas(smooth)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    var count = 0
    for (dy in -2..2) for (dx in -2..2) {
        paint.alpha = 255 / (++count)
        canvas.drawBitmap(small, dx.toFloat(), dy.toFloat(), paint)
    }
    return Wall(crop,smooth)
}

data class Track(val title: String, val artist: String, val cover: Bitmap?)
class MusicAccess : NotificationListenerService() {
    companion object { val track = MutableStateFlow<Track?>(null) }
    private val manager by lazy { getSystemService(MediaSessionManager::class.java) }
    private var player: MediaController? = null
    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = refresh()
        override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
        override fun onSessionDestroyed() { track.value = null }
    }
    private val listener = MediaSessionManager.OnActiveSessionsChangedListener { bind(it.orEmpty()) }
    private fun bind(players: List<MediaController>) {
        player?.unregisterCallback(callback)
        player = players.firstOrNull { it.packageName == spotify }
        player?.registerCallback(callback)
        refresh()
    }
    private fun refresh() {
        val meta = player?.metadata
        track.value = if (player?.playbackState?.state == PlaybackState.STATE_PLAYING && meta != null)
            Track(meta.description.title?.toString().orEmpty(), meta.description.subtitle?.toString().orEmpty(),
                meta.description.iconBitmap) else null
    }
    override fun onListenerConnected() {
        val name = ComponentName(this, javaClass)
        runCatching {
            manager.addOnActiveSessionsChangedListener(listener, name)
            bind(manager.getActiveSessions(name))
        }
    }
    override fun onListenerDisconnected() {
        manager.removeOnActiveSessionsChangedListener(listener)
        bind(emptyList())
    }
    override fun onDestroy() { onListenerDisconnected(); super.onDestroy() }
}
