package com.usaginoyami.gallery

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Item guardado na pasta privada. [id] é sempre negativo (para não bater com ids do MediaStore). */
data class PrivateItem(
    val id: Long,
    val file: String,        // nome do arquivo dentro da pasta privada
    val name: String,        // nome original
    val takenMs: Long,
    val isVideo: Boolean,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val size: Long,
    val origin: String,      // álbum de onde veio
)

object PrivateIndex {
    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "")

    private fun unesc(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                sb.append(
                    when (s[i + 1]) {
                        't' -> '\t'
                        'n' -> '\n'
                        else -> s[i + 1]
                    },
                )
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    fun encode(items: List<PrivateItem>): String = items.joinToString("\n") {
        listOf(it.id, esc(it.file), esc(it.name), it.takenMs, it.isVideo, it.width, it.height, it.durationMs, it.size, esc(it.origin)).joinToString("\t")
    }

    fun decode(text: String): List<PrivateItem> = text.lineSequence().mapNotNull { line ->
        val f = line.split('\t')
        if (f.size != 10) return@mapNotNull null
        try {
            PrivateItem(
                id = f[0].toLong(), file = unesc(f[1]), name = unesc(f[2]), takenMs = f[3].toLong(), isVideo = f[4].toBooleanStrict(),
                width = f[5].toInt(), height = f[6].toInt(), durationMs = f[7].toLong(), size = f[8].toLong(), origin = unesc(f[9]),
            )
        } catch (e: Exception) {
            null
        }
    }.toList()

    /** Próximo id (negativo) livre. */
    fun nextId(items: List<PrivateItem>): Long = (items.minOfOrNull { it.id } ?: 0L).coerceAtMost(0L) - 1

    /** Nome do arquivo guardado: só o id e a extensão do original ("p7.jpg"). */
    fun storedName(id: Long, originalName: String): String {
        val ext = originalName.substringAfterLast('.', "").lowercase().filter { it.isLetterOrDigit() }.take(5)
        return "p${-id}" + if (ext.isNotEmpty()) ".$ext" else ""
    }

    /** Vira um [Media] para reaproveitar a grade e o visualizador. [dir] é o caminho da pasta privada. */
    fun toMedia(item: PrivateItem, dir: String): Media = Media(
        id = item.id,
        uri = Vault.SCHEME + item.file,
        isVideo = item.isVideo,
        name = item.name,
        takenMs = item.takenMs,
        bucketId = -1,
        bucket = item.origin.ifBlank { "Privada" },
        durationMs = item.durationMs,
        size = item.size,
        width = item.width,
        height = item.height,
    )
}

/** PIN: guarda só um resumo com sal (PBKDF2), nunca o número. */
object Pin {
    const val MIN = 4
    const val MAX = 12
    private const val ITER = 60_000

    fun isValid(pin: String): Boolean = pin.length in MIN..MAX && pin.all { it in '0'..'9' }

    fun newSalt(): ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }

    fun hash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, ITER, 256)).encoded

    fun verify(pin: String, salt: ByteArray, expected: ByteArray): Boolean =
        MessageDigest.isEqual(hash(pin, salt), expected)
}

/** Bloqueio por tentativas erradas: 5 erros trava por 30 s, e dobra a cada 5 erros seguintes (máx. 30 min). */
data class GateState(val fails: Int = 0, val lockedUntil: Long = 0L)

object PinGate {
    private const val FREE_TRIES = 5
    private const val BASE_MS = 30_000L
    private const val MAX_MS = 30 * 60_000L

    fun remainingMs(s: GateState, now: Long): Long = (s.lockedUntil - now).coerceAtLeast(0L)

    /** Resultado de uma tentativa. Se ainda está travado, a tentativa nem conta. */
    fun attempt(s: GateState, correct: Boolean, now: Long): GateState {
        if (remainingMs(s, now) > 0) return s
        if (correct) return GateState()
        val fails = s.fails + 1
        if (fails % FREE_TRIES != 0) return s.copy(fails = fails)
        val level = (fails / FREE_TRIES - 1).coerceAtMost(10)
        val wait = (BASE_MS shl level).coerceAtMost(MAX_MS)
        return GateState(fails, now + wait)
    }

    fun triesLeft(s: GateState): Int = FREE_TRIES - (s.fails % FREE_TRIES)
}
