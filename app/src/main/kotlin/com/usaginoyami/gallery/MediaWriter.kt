package com.usaginoyami.gallery

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.provider.MediaStore
import java.io.OutputStream

/** Resultado de uma operação em lote. */
data class BatchResult(val ok: Int, val skipped: Int = 0, val failed: Int = 0)

/** Escreve no MediaStore: copiar para outra pasta, mover (trocar a pasta), cópia limpa de metadados. */
object MediaWriter {

    private const val MAX_CLEAN_BYTES = 120L * 1024 * 1024

    private fun collection(isVideo: Boolean): Uri =
        if (isVideo) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    /** Cria um item novo em [relPath] e deixa [write] preencher o conteúdo. Se algo falha, não sobra arquivo pela metade. */
    fun insert(
        context: Context,
        name: String,
        isVideo: Boolean,
        relPath: String,
        takenMs: Long,
        write: (OutputStream) -> Unit,
    ): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, FolderLogic.mimeOf(name, isVideo))
            put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            if (takenMs > 0) put(MediaStore.MediaColumns.DATE_TAKEN, takenMs)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = (try { resolver.insert(collection(isVideo), values) } catch (e: Exception) { null }) ?: return null
        return try {
            (resolver.openOutputStream(uri) ?: error("sem saída")).use(write)
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: Exception) {
            try { resolver.delete(uri, null, null) } catch (_: Exception) {}
            null
        }
    }

    /** Copia [m] para [relPath] (sem confirmação do sistema: o app é o dono da cópia). */
    fun copy(context: Context, m: Media, relPath: String): Boolean =
        insert(context, m.name, m.isVideo, relPath, m.takenMs) { out ->
            (context.contentResolver.openInputStream(Uri.parse(m.uri)) ?: error("sem leitura")).use { it.copyTo(out) }
        } != null

    fun copyAll(context: Context, items: List<Media>, pathFor: (Media) -> String): BatchResult {
        var ok = 0
        var failed = 0
        for (m in items) if (copy(context, m, pathFor(m))) ok++ else failed++
        return BatchResult(ok, failed = failed)
    }

    /** Pede ao Android permissão para alterar estes itens (mostra a confirmação do sistema). */
    fun writeRequest(context: Context, items: List<Media>): IntentSender =
        MediaStore.createWriteRequest(context.contentResolver, items.map { Uri.parse(it.uri) }).intentSender

    /** Depois do OK do usuário: troca a pasta de cada item. */
    fun applyMove(context: Context, moves: List<Pair<Media, String>>): BatchResult {
        var ok = 0
        var failed = 0
        for ((m, rel) in moves) {
            val values = ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, rel) }
            val done = try { context.contentResolver.update(Uri.parse(m.uri), values, null, null) > 0 } catch (e: Exception) { false }
            if (done) ok++ else failed++
        }
        return BatchResult(ok, failed = failed)
    }

    /** Cópias sem metadados em Pictures/Limpas. Só JPEG e PNG; o resto é ignorado. Os originais não são mexidos. */
    fun cleanAll(context: Context, items: List<Media>): BatchResult {
        var ok = 0
        var skipped = 0
        var failed = 0
        for (m in items) {
            if (m.isVideo || (m.size > MAX_CLEAN_BYTES)) { skipped++; continue }
            val clean = try {
                val bytes = context.contentResolver.openInputStream(Uri.parse(m.uri))?.use { it.readBytes() }
                bytes?.let { MetadataStripper.strip(it) }
            } catch (e: Exception) { null }
            if (clean == null) { skipped++; continue }
            val uri = insert(context, FolderLogic.cleanName(m.name), false, FolderLogic.CLEAN_DIR, m.takenMs) { it.write(clean) }
            if (uri != null) ok++ else failed++
        }
        return BatchResult(ok, skipped, failed)
    }
}
