package com.usaginoyami.gallery

import java.io.ByteArrayOutputStream

/** Remove metadados (GPS, câmera, data, comentários) de JPEG e PNG, sem recomprimir a imagem. Kotlin puro. */
object MetadataStripper {

    enum class Kind { JPEG, PNG, OTHER }

    fun kind(b: ByteArray): Kind = when {
        b.size > 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte() -> Kind.JPEG
        b.size > 8 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() && b[2] == 'N'.code.toByte() && b[3] == 'G'.code.toByte() -> Kind.PNG
        else -> Kind.OTHER
    }

    /** Devolve os bytes limpos, ou null se o formato não é suportado / o arquivo está quebrado. */
    fun strip(b: ByteArray): ByteArray? = try {
        when (kind(b)) {
            Kind.JPEG -> stripJpeg(b)
            Kind.PNG -> stripPng(b)
            Kind.OTHER -> null
        }
    } catch (e: IndexOutOfBoundsException) {
        null
    }

    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
    private fun be16(b: ByteArray, i: Int) = (u8(b, i) shl 8) or u8(b, i + 1)
    private fun be32(b: ByteArray, i: Int) = (u8(b, i).toLong() shl 24) or (u8(b, i + 1).toLong() shl 16) or (u8(b, i + 2).toLong() shl 8) or u8(b, i + 3).toLong()

    private val ICC = "ICC_PROFILE".toByteArray() + byteArrayOf(0)

    private fun startsWith(b: ByteArray, at: Int, pre: ByteArray): Boolean {
        if (at + pre.size > b.size) return false
        for (i in pre.indices) if (b[at + i] != pre[i]) return false
        return true
    }

    private fun stripJpeg(b: ByteArray): ByteArray? {
        val out = ByteArrayOutputStream(b.size)
        out.write(0xFF); out.write(0xD8)
        var i = 2
        var orientation = 1
        val kept = ByteArrayOutputStream()
        while (true) {
            if (i + 1 >= b.size) return null
            if (u8(b, i) != 0xFF) return null
            var marker = u8(b, i + 1)
            while (marker == 0xFF) { i++; marker = u8(b, i + 1) } // preenchimento
            if (marker == 0xDA) break // SOS: o resto (imagem) vai inteiro
            if (marker == 0xD9) return null
            if (marker in 0xD0..0xD8 || marker == 0x01) { kept.write(0xFF); kept.write(marker); i += 2; continue }
            val len = be16(b, i + 2)
            if (len < 2 || i + 2 + len > b.size) return null
            val segStart = i
            val segEnd = i + 2 + len
            val data = i + 4
            val keep = when (marker) {
                0xE0, 0xEE -> true                         // JFIF, Adobe (cor)
                0xE2 -> startsWith(b, data, ICC)           // só perfil de cor
                0xE1 -> { if (orientation == 1) orientation = exifOrientation(b, data, segEnd); false }
                in 0xE3..0xEF, 0xFE -> false               // outros APPn e comentário
                else -> true                               // tabelas, SOF etc.
            }
            if (keep) kept.write(b, segStart, segEnd - segStart)
            i = segEnd
        }
        val keptBytes = kept.toByteArray()
        // JFIF (APP0) precisa vir logo depois do SOI; a orientação entra depois dele.
        var pos = 0
        if (keptBytes.size > 4 && u8(keptBytes, 0) == 0xFF && u8(keptBytes, 1) == 0xE0) {
            val l = 2 + be16(keptBytes, 2)
            out.write(keptBytes, 0, l); pos = l
        }
        if (orientation in 2..8) out.write(orientationSegment(orientation))
        out.write(keptBytes, pos, keptBytes.size - pos)
        out.write(b, i, b.size - i)
        return out.toByteArray()
    }

    /** Lê a Orientation (tag 0x0112) de um segmento EXIF; 1 se não achar. */
    internal fun exifOrientation(b: ByteArray, data: Int, end: Int): Int {
        if (!startsWith(b, data, "Exif".toByteArray() + byteArrayOf(0, 0))) return 1
        val t = data + 6
        if (t + 8 > end) return 1
        val little = u8(b, t) == 'I'.code
        fun r16(o: Int) = if (little) u8(b, o) or (u8(b, o + 1) shl 8) else be16(b, o)
        fun r32(o: Int) = if (little) (u8(b, o) or (u8(b, o + 1) shl 8) or (u8(b, o + 2) shl 16) or (u8(b, o + 3) shl 24)) else be32(b, o).toInt()
        val ifd = t + r32(t + 4)
        if (ifd < t || ifd + 2 > end) return 1
        val n = r16(ifd)
        for (k in 0 until n) {
            val e = ifd + 2 + k * 12
            if (e + 12 > end) return 1
            if (r16(e) == 0x0112) return r16(e + 8).takeIf { it in 1..8 } ?: 1
        }
        return 1
    }

    /** APP1 mínimo só com a orientação (34 bytes). */
    internal fun orientationSegment(o: Int): ByteArray = byteArrayOf(
        0xFF.toByte(), 0xE1.toByte(), 0x00, 0x20,
        'E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0,
        'M'.code.toByte(), 'M'.code.toByte(), 0x00, 0x2A, 0, 0, 0, 8,
        0x00, 0x01,
        0x01, 0x12, 0x00, 0x03, 0, 0, 0, 1, 0x00, o.toByte(), 0, 0,
        0, 0, 0, 0,
    )

    private val PNG_DROP = setOf("tEXt", "zTXt", "iTXt", "eXIf", "tIME")

    private fun stripPng(b: ByteArray): ByteArray? {
        val out = ByteArrayOutputStream(b.size)
        out.write(b, 0, 8)
        var i = 8
        var sawEnd = false
        while (i + 12 <= b.size) {
            val len = be32(b, i)
            if (len < 0 || i + 12L + len > b.size) return null
            val type = String(b, i + 4, 4, Charsets.ISO_8859_1)
            val total = 12 + len.toInt()
            if (type !in PNG_DROP) out.write(b, i, total)
            i += total
            if (type == "IEND") { sawEnd = true; break }
        }
        return if (sawEnd) out.toByteArray() else null
    }
}
