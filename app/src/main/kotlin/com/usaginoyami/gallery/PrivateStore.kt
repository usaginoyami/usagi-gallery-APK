package com.usaginoyami.gallery

import android.content.Context
import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.net.Uri
import android.util.Base64
import android.util.Size
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Pasta privada: os arquivos ficam na memória interna do app (fora do MediaStore, então nenhuma
 * outra galeria vê), CRIPTOGRAFADOS (ver [Vault]), junto de um índice também criptografado.
 * Desinstalar o app apaga tudo, inclusive a chave.
 */
class PrivateStore(context: Context) {
    private val app = context.applicationContext
    private val vault = Vault.get(app)
    val dir: File = vault.dir.also {
        try { File(it, ".nomedia").createNewFile() } catch (_: Exception) {}
    }
    private val legacyIndex = File(dir, "index.tsv")   // versão 0.2: texto aberto
    private val indexFile = File(dir, "index.enc")
    private val indexBak = File(dir, "index.bak")
    private val prefs = app.getSharedPreferences("usagi_private", Context.MODE_PRIVATE)

    // ---------- PIN ----------

    fun hasPin(): Boolean = prefs.contains("hash")

    fun setPin(pin: String) {
        val salt = Pin.newSalt()
        val hash = Pin.hash(pin, salt)
        prefs.edit()
            .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("hash", Base64.encodeToString(hash, Base64.NO_WRAP))
            .putInt("fails", 0).putLong("until", 0L)
            .apply()
    }

    fun gate(): GateState = GateState(prefs.getInt("fails", 0), prefs.getLong("until", 0L))

    /** Confere o PIN respeitando o bloqueio por tentativas. Devolve (acertou, estado do bloqueio). */
    fun attempt(pin: String, now: Long): Pair<Boolean, GateState> {
        val before = gate()
        if (PinGate.remainingMs(before, now) > 0) return false to before
        val salt = Base64.decode(prefs.getString("salt", "") ?: "", Base64.NO_WRAP)
        val hash = Base64.decode(prefs.getString("hash", "") ?: "", Base64.NO_WRAP)
        val ok = salt.isNotEmpty() && Pin.verify(pin, salt, hash)
        val after = PinGate.attempt(before, ok, now)
        prefs.edit().putInt("fails", after.fails).putLong("until", after.lockedUntil).apply()
        return ok to after
    }

    // ---------- itens ----------

    private fun readIndex(): List<PrivateItem> =
        PrivateIndex.decode(vault.read(indexFile).use { it.readBytes() }.toString(Charsets.UTF_8))

    fun load(): List<PrivateItem> {
        val list = try {
            when {
                indexFile.exists() -> try {
                    readIndex()
                } catch (e: Exception) {
                    // Gravação interrompida: volta a cópia de segurança (os bytes são os mesmos, o nome também).
                    if (!indexBak.exists()) throw e
                    indexBak.copyTo(indexFile, overwrite = true)
                    readIndex()
                }
                legacyIndex.exists() -> PrivateIndex.decode(legacyIndex.readText())
                else -> emptyList()
            }
        } catch (e: Exception) {
            emptyList()
        }
        return list.filter { File(dir, it.file).exists() }
    }

    private fun save(list: List<PrivateItem>) {
        if (indexFile.exists()) try { indexFile.copyTo(indexBak, overwrite = true) } catch (_: Exception) {}
        val bytes = PrivateIndex.encode(list).toByteArray(Charsets.UTF_8)
        vault.write(indexFile) { it.write(bytes) }
        legacyIndex.delete()
    }

    fun toMedia(list: List<PrivateItem>): List<Media> =
        GalleryLogic.sortNewestFirst(list.map { PrivateIndex.toMedia(it, dir.path) })

    private fun jpeg(b: Bitmap): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()

    private fun writeThumb(name: String, bitmap: Bitmap?) {
        if (bitmap == null) return
        try {
            val bytes = jpeg(bitmap)
            vault.write(vault.file(vault.thumbName(name))) { it.write(bytes) }
        } catch (_: Exception) {}
    }

    /** Copia (criptografando) os itens para cá. Devolve os que deram certo (só esses podem ser apagados do original). */
    fun addAll(items: List<Media>): List<Media> {
        val list = load().toMutableList()
        val done = ArrayList<Media>()
        for (m in items) {
            val id = PrivateIndex.nextId(list)
            val name = PrivateIndex.storedName(id, m.name) + ".enc"
            val target = vault.file(name)
            try {
                val uri = Uri.parse(m.uri)
                val input = app.contentResolver.openInputStream(uri) ?: continue
                val copied = input.use { i -> vault.write(target) { o -> i.copyTo(o) } }
                if (m.size > 0 && copied != m.size) { target.delete(); continue }
                val thumb = try { app.contentResolver.loadThumbnail(uri, Size(300, 300), null) } catch (_: Exception) { null }
                writeThumb(name, thumb)
                list += PrivateItem(id, name, m.name, m.takenMs, m.isVideo, m.width, m.height, m.durationMs, copied, m.bucket)
                done += m
            } catch (e: Exception) {
                target.delete()
                File(dir, vault.thumbName(name)).delete()
            }
        }
        if (done.isNotEmpty()) save(list)
        return done
    }

    /** Versão 0.2 guardava os arquivos sem criptografia: criptografa o que sobrou, confere e só então apaga o original. */
    fun migrateLegacy(): Int {
        val list = load().toMutableList()
        var changed = 0
        for ((idx, item) in list.withIndex()) {
            if (item.file.endsWith(".enc")) continue
            val old = File(dir, item.file)
            val name = item.file + ".enc"
            val target = vault.file(name)
            try {
                old.inputStream().use { i -> vault.write(target) { o -> i.copyTo(o) } }
                val back = vault.read(target).use { i ->
                    var n = 0L
                    val buf = ByteArray(64 * 1024)
                    while (true) { val r = i.read(buf); if (r < 0) break; n += r }
                    n
                }
                if (back != old.length()) { target.delete(); continue }
                val sz = Size(300, 300)
                val thumb = try {
                    if (item.isVideo) ThumbnailUtils.createVideoThumbnail(old, sz, null) else ThumbnailUtils.createImageThumbnail(old, sz, null)
                } catch (_: Exception) { null }
                writeThumb(name, thumb)
                list[idx] = item.copy(file = name)
                old.delete()
                changed++
            } catch (e: Exception) {
                target.delete()
            }
        }
        if (changed > 0 || (legacyIndex.exists() && !indexFile.exists())) save(list)
        return changed
    }

    private fun deleteFiles(item: PrivateItem) {
        File(dir, item.file).delete()
        File(dir, vault.thumbName(item.file)).delete()
    }

    /** Devolve para a galeria (Pictures/Restaurados ou Movies/Restaurados) e tira da pasta privada. */
    fun restore(ids: Set<Long>): BatchResult {
        val list = load().toMutableList()
        var ok = 0
        var failed = 0
        for (item in list.filter { it.id in ids }) {
            val file = File(dir, item.file)
            val rel = if (item.isVideo) FolderLogic.RESTORE_VIDEOS else FolderLogic.RESTORE_PHOTOS
            val uri = try {
                MediaWriter.insert(app, item.name, item.isVideo, rel, item.takenMs) { out -> vault.read(file).use { it.copyTo(out) } }
            } catch (e: Exception) { null }
            if (uri != null) { deleteFiles(item); list.remove(item); ok++ } else failed++
        }
        save(list)
        return BatchResult(ok, failed = failed)
    }

    fun delete(ids: Set<Long>): Int {
        val list = load().toMutableList()
        val gone = list.filter { it.id in ids }
        gone.forEach { deleteFiles(it) }
        list.removeAll(gone.toSet())
        save(list)
        return gone.size
    }

    /** Apaga as cópias descriptografadas temporárias (vídeos que foram tocados). */
    fun clearCache() = vault.clearCache()
}
