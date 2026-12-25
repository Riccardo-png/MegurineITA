package moe.megurine.music.music.api
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.megurine.music.music.MusicSettings
import moe.megurine.music.music.Song
import moe.megurine.music.music.store.LocalSongs
import moe.megurine.music.music.store.MusicLibrary

object Downloader {
    sealed interface Result {
        data class Success(val path: String) : Result
        data class Failure(val message: String) : Result
    }

    suspend fun download(context: Context, song: Song): Result = withContext(Dispatchers.IO) {
        val settings = MusicLibrary.settings.value
        val br = settings.downloadQuality.br
        val info = StreamApi.resolveStream(song, br)
            ?: return@withContext Result.Failure("Impossibile ottenere il link di download")

        val tempFile = File(context.cacheDir, "dl_${System.nanoTime()}.tmp")
        val taggedFile = File(context.cacheDir, "tg_${System.nanoTime()}.tmp")
        try {
            val headers = mapOf("User-Agent" to "Mozilla/5.0 (Linux; Android 14)")
            var code = HttpClient.downloadTo(info.url, tempFile, 15_000, 30_000, headers)
            if (code !in 200..299) {
                val fresh = StreamApi.resolveStream(song, br, force = true)
                if (fresh != null) {
                    code = HttpClient.downloadTo(fresh.url, tempFile, 15_000, 30_000, headers)
                }
            }
            if (code !in 200..299) {
                val msg = if (code < 0) "Download non riuscito" else "Download non riuscito (HTTP $code)"
                return@withContext Result.Failure(msg)
            }

            val format = probeAudio(tempFile)
            val isFlac = format == AudioFormat.FLAC
            val ext = if (isFlac) ".flac" else ".mp3"
            val mime = if (isFlac) "audio/flac" else "audio/mpeg"

            val baseName = when (settings.downloadNamePattern) {
                MusicSettings.DOWNLOAD_NAME_ARTIST_SONG -> "${song.artistText} - ${song.name}"
                MusicSettings.DOWNLOAD_NAME_SONG -> song.name
                else -> "${song.name} - ${song.artistText}"
            }
            val fileName = (baseName + ext).replace(Regex("[\\\\/:*?\"<>|]"), "_")

            val meta = if (settings.downloadMetadata) {
                runCatching { gatherDownloadMeta(song) }.getOrNull()
            } else {
                null
            }
            val useTagged = buildTaggedAudio(tempFile, taggedFile, format, meta)
            val source = if (useTagged) taggedFile else tempFile

            val treeUri = settings.downloadTreeUri.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
            val result = if (treeUri != null) {
                writeToPickedDir(context, treeUri, fileName, mime, source)
            } else {
                writeToMediaStore(context, song, fileName, mime, source, settings.downloadMetadata)
            }
            if (result is Result.Success) LocalSongs.notifyChanged()
            result
        } finally {
            tempFile.delete()
            taggedFile.delete()
        }
    }

    private fun writeToPickedDir(
        context: Context,
        treeUri: Uri,
        fileName: String,
        mime: String,
        source: File,
    ): Result {
        val displayName = fileName.substringBeforeLast('.')
        val dir = DocumentFile.fromTreeUri(context, treeUri)
            ?: return Result.Failure("Impossibile aprire la cartella scelta")
        if (!dir.canWrite()) return Result.Failure("La cartella scelta non è scrivibile")
        val doc = dir.createFile(mime, displayName)
            ?: return Result.Failure("Impossibile creare il file nella cartella scelta")
        return try {
            context.contentResolver.openOutputStream(doc.uri)?.use { output ->
                source.inputStream().use { input -> input.copyTo(output, 64 * 1024) }
            } ?: return Result.Failure("Scrittura del file non riuscita")
            val display = MusicLibrary.settings.value.downloadPath
            Result.Success("Salvato in $display$fileName")
        } catch (t: Throwable) {
            runCatching { doc.delete() }.let {}
            Result.Failure(t.message ?: "Download non riuscito")
        }
    }

    private fun writeToMediaStore(
        context: Context,
        song: Song,
        fileName: String,
        mime: String,
        source: File,
        writeMetadata: Boolean,
    ): Result {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
            if (writeMetadata) {
                put(MediaStore.Audio.Media.TITLE, song.name)
                put(MediaStore.Audio.Media.ARTIST, song.artistText)
                put(MediaStore.Audio.Media.ALBUM, song.albumText)
            }
        }
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: return Result.Failure("Impossibile creare il file di download")

        try {
            resolver.openOutputStream(uri)?.use { output ->
                source.inputStream().use { input -> input.copyTo(output, 64 * 1024) }
            } ?: return Result.Failure("Scrittura del file non riuscita")

            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) },
                null,
                null,
            )
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }.let {}
            return Result.Failure(t.message ?: "Download non riuscito")
        }
        return Result.Success("Salvato in Musica/$fileName")
    }
}
