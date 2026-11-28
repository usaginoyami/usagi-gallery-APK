package com.usaginoyami.gallery

import android.content.Context
import androidx.security.crypto.EncryptedFile
import androidx.security.crypto.MasterKey
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.key.Keyer
import coil.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Cofre da pasta privada: cada arquivo é criptografado (AES-256-GCM em blocos, via Tink/Jetpack Security)
 * com uma chave que vive no Android Keystore e não sai do aparelho.
 *
 * Atenção: o nome do arquivo entra na autenticação do GCM, então um arquivo criptografado NÃO pode ser
 * renomeado. Por isso o nome é definido uma vez e nunca muda.
 */
class Vault private constructor(private val app: Context) {

    val dir: File = File(app.filesDir, "private").also { it.mkdirs() }

    /** Cópia temporária descriptografada (só para tocar vídeo). Esvaziada ao bloquear e ao abrir o app. */
    private val cache: File = File(app.cacheDir, "vault_view")

    private val masterKey: MasterKey by lazy {
        MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
    }

    private fun enc(f: File): EncryptedFile =
        EncryptedFile.Builder(app, f, masterKey, EncryptedFile.FileEncryptionScheme.AES256_GCM_HKDF_4KB).build()

    fun file(name: String): File {
        require('/' !in name && '\\' !in name && name != ".." && name != ".") { "nome inválido" }
        return File(dir, name)
    }

    fun thumbName(name: String) = "$name.t"

    /** Grava criptografado. O EncryptedFile não sobrescreve, então apaga antes. */
    fun <T> write(f: File, block: (OutputStream) -> T): T {
        f.delete()
        try {
            return enc(f).openFileOutput().use(block)
        } catch (e: Exception) {
            f.delete()
            throw e
        }
    }

    fun read(f: File): InputStream = enc(f).openFileInput()

    fun readBytes(f: File): ByteArray = read(f).use { it.readBytes() }

    /** Bytes para a grade/visualizador: a miniatura (se pedida e existir) ou o arquivo inteiro. */
    fun imageBytes(name: String, thumb: Boolean): ByteArray {
        if (thumb) {
            val t = file(thumbName(name))
            if (t.exists()) return readBytes(t)
        }
        return readBytes(file(name))
    }

    /** Descriptografa para a cache e devolve "file://…" (tocar vídeo). */
    fun plainUri(name: String): String {
        cache.mkdirs()
        val out = File(cache, name.removeSuffix(".enc"))
        if (!out.exists() || out.length() == 0L) {
            val tmp = File(cache, out.name + ".part")
            tmp.delete()
            read(file(name)).use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
            if (!tmp.renameTo(out)) { tmp.delete(); throw java.io.IOException("cache") }
        }
        return "file://" + out.path
    }

    fun clearCache() {
        cache.listFiles()?.forEach { it.delete() }
    }

    companion object {
        const val SCHEME = "vault://"

        @Volatile private var instance: Vault? = null

        fun get(context: Context): Vault = instance ?: synchronized(this) {
            instance ?: Vault(context.applicationContext).also { it.clearCache(); instance = it }
        }

        fun isVaultUri(uri: String) = uri.startsWith(SCHEME)

        fun nameOf(uri: String) = uri.removePrefix(SCHEME)
    }
}

/** Dado entregue ao Coil para carregar do cofre. */
data class VaultData(val file: String, val thumb: Boolean)

/** O que mandar ao Coil para uma mídia: o dado do cofre ou o Uri normal. */
fun Media.coilData(thumb: Boolean): Any =
    if (Vault.isVaultUri(uri)) VaultData(Vault.nameOf(uri), thumb) else android.net.Uri.parse(uri)

class VaultKeyer : Keyer<VaultData> {
    override fun key(data: VaultData, options: Options): String = "vault:${data.file}:${data.thumb}"
}

class VaultFetcher(
    private val data: VaultData,
    private val vault: Vault,
    private val options: Options,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val bytes = withContext(Dispatchers.IO) { vault.imageBytes(data.file, data.thumb) }
        return SourceResult(
            source = ImageSource(Buffer().write(bytes), options.context),
            mimeType = null,
            dataSource = DataSource.DISK,
        )
    }

    class Factory(private val vault: Vault) : Fetcher.Factory<VaultData> {
        override fun create(data: VaultData, options: Options, imageLoader: ImageLoader): Fetcher =
            VaultFetcher(data, vault, options)
    }
}
