package com.wye.orbis.data.audio

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val LOCAL_MUSIC = "local"

suspend fun importAudio(context: Context, uris: List<Uri>): List<MusicTrack> = withContext(Dispatchers.IO) {
    uris.distinct().mapNotNull { uri ->
        runCatching {
            val resolver = context.contentResolver
            if (uri.scheme == "content") {
                resolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment.orEmpty()
            MediaMetadataRetriever().use { mmr ->
                mmr.setDataSource(context, uri)
                require(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
                val key = UUID.nameUUIDFromBytes(uri.toString().toByteArray())
                val cover = mmr.embeddedPicture?.let {
                    val file = File(context.filesDir, "art-$key")
                    file.writeBytes(it)
                    Uri.fromFile(file).toString()
                }
                MusicTrack(
                    id = "$LOCAL_MUSIC:$uri",
                    title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: name.substringBeforeLast('.'),
                    artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: "未知艺人",
                    album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty(),
                    coverUrl = cover,
                    durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
                    sourceId = LOCAL_MUSIC,
                    quality = name.substringAfterLast('.', "本地").uppercase(),
                )
            }
        }.getOrNull()
    }
}

fun localAlbums(tracks: List<MusicTrack>) = tracks.groupBy { it.album }.map { (album, songs) ->
    MusicPlaylist("local:" + UUID.nameUUIDFromBytes(album.toByteArray()), album.ifBlank { "本地音乐" },
        "${songs.size} 首", songs.firstNotNullOfOrNull { it.coverUrl }, songs)
}
