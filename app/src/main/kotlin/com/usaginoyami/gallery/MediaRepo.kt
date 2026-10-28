package com.usaginoyami.gallery

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Lê fotos e vídeos do MediaStore e monta os pedidos de lixeira/apagar do sistema. */
object MediaRepo {

    private val FILES: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)

    private val PROJECTION = arrayOf(
        MediaStore.Files.FileColumns._ID,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.DATE_TAKEN,
        MediaStore.MediaColumns.DATE_ADDED,
        MediaStore.MediaColumns.BUCKET_ID,
        MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        MediaStore.MediaColumns.DURATION,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.MediaColumns.RELATIVE_PATH,
    )

    /** Número que o Android incrementa a cada mudança no MediaStore (Android 11+). -1 se não deu para ler. */
    fun generation(context: Context): Long = try {
        MediaStore.getGeneration(context, MediaStore.VOLUME_EXTERNAL)
    } catch (e: Exception) {
        -1L
    }

    /** [trashed] = false: a galeria; true: só o que está na lixeira do sistema. */
    fun load(context: Context, trashed: Boolean): List<Media> {
        val args = Bundle().apply {
            putString(
                ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)",
            )
            putStringArray(
                ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                arrayOf(
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
                ),
            )
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, if (trashed) MediaStore.MATCH_ONLY else MediaStore.MATCH_EXCLUDE)
        }
        val out = ArrayList<Media>()
        try {
            context.contentResolver.query(FILES, PROJECTION, args, null)?.use { c ->
                val iId = c.getColumnIndexOrThrow(PROJECTION[0])
                val iType = c.getColumnIndexOrThrow(PROJECTION[1])
                val iName = c.getColumnIndexOrThrow(PROJECTION[2])
                val iTaken = c.getColumnIndexOrThrow(PROJECTION[3])
                val iAdded = c.getColumnIndexOrThrow(PROJECTION[4])
                val iBucketId = c.getColumnIndexOrThrow(PROJECTION[5])
                val iBucket = c.getColumnIndexOrThrow(PROJECTION[6])
                val iDuration = c.getColumnIndexOrThrow(PROJECTION[7])
                val iSize = c.getColumnIndexOrThrow(PROJECTION[8])
                val iW = c.getColumnIndexOrThrow(PROJECTION[9])
                val iH = c.getColumnIndexOrThrow(PROJECTION[10])
                val iPath = c.getColumnIndexOrThrow(PROJECTION[11])
                while (c.moveToNext()) {
                    val id = c.getLong(iId)
                    val video = c.getInt(iType) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    val taken = c.getLong(iTaken)
                    out += Media(
                        id = id,
                        uri = ContentUris.withAppendedId(base, id).toString(),
                        isVideo = video,
                        name = c.getString(iName).orEmpty(),
                        takenMs = if (taken > 0) taken else c.getLong(iAdded) * 1000,
                        bucketId = c.getLong(iBucketId),
                        bucket = c.getString(iBucket).orEmpty(),
                        durationMs = if (video) c.getLong(iDuration) else 0,
                        size = c.getLong(iSize),
                        width = c.getInt(iW),
                        height = c.getInt(iH),
                        relativePath = c.getString(iPath).orEmpty(),
                    )
                }
            }
        } catch (e: SecurityException) {
            // Sem permissão (ainda): lista vazia.
        }
        return GalleryLogic.sortNewestFirst(out)
    }

    /** Pede ao sistema para mover para a lixeira (trash = true) ou restaurar (false). O Android mostra a confirmação. */
    fun trashRequest(context: Context, items: List<Media>, trash: Boolean): IntentSender =
        MediaStore.createTrashRequest(context.contentResolver, items.map { Uri.parse(it.uri) }, trash).intentSender

    /** Apagar de vez (o Android pede confirmação). */
    fun deleteRequest(context: Context, items: List<Media>): IntentSender =
        MediaStore.createDeleteRequest(context.contentResolver, items.map { Uri.parse(it.uri) }).intentSender
}

/** Favoritos do app (guardados só no aparelho, por id do MediaStore). */
class FavStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("usagi_gallery", Context.MODE_PRIVATE)

    var ids by mutableStateOf<Set<Long>>(emptySet())
        private set

    init {
        ids = prefs.getStringSet("favs", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
    }

    fun addAll(add: Collection<Long>) = save(ids + add)

    fun removeAll(remove: Collection<Long>) = save(ids - remove.toSet())

    fun toggle(id: Long) = save(if (id in ids) ids - id else ids + id)

    private fun save(next: Set<Long>) {
        ids = next
        prefs.edit().putStringSet("favs", next.map { it.toString() }.toSet()).apply()
    }
}
