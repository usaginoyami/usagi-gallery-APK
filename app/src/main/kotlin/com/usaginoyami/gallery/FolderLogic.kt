package com.usaginoyami.gallery

/** Agrupar por pasta e escolher a pasta de destino ao mover/copiar (Kotlin puro). */
object FolderLogic {

    /**
     * Uma seção por pasta (a Câmera primeiro, depois a pasta com o item mais novo).
     * [items] já deve estar do mais novo pro mais antigo.
     */
    fun sectionsByFolder(items: List<Media>): List<GridRow> {
        val rows = ArrayList<GridRow>(items.size + 16)
        for (album in GalleryLogic.albums(items)) {
            val inAlbum = items.filter { it.bucketId == album.bucketId }
            rows += GridRow.Header("${album.name} · ${inAlbum.size}", "b${album.bucketId}")
            for (m in inAlbum) rows += GridRow.Cell(m)
        }
        return rows
    }

    private val imageRoots = listOf("DCIM", "Pictures")
    private val videoRoots = listOf("DCIM", "Movies", "Pictures")

    /** Nome de pasta válido: sem barras e símbolos proibidos, sem pontos nas pontas. Vazio = inválido. */
    fun cleanAlbumName(raw: String): String =
        raw.map { if (it in "\\/:*?\"<>|\u0000") ' ' else it }
            .joinToString("")
            .trim()
            .trim('.')
            .replace(Regex("\\s+"), " ")
            .take(60)

    /**
     * Pasta de destino (RELATIVE_PATH do MediaStore, terminada em "/").
     * Se o álbum existente já tem uma pasta válida para o tipo do arquivo, usa ela;
     * senão cria "Pictures/Nome/" (fotos) ou "Movies/Nome/" (vídeos).
     */
    fun destination(isVideo: Boolean, albumName: String, existingPath: String?): String {
        val ok = existingPath?.let { p ->
            val top = p.trim('/').substringBefore('/')
            top in (if (isVideo) videoRoots else imageRoots)
        } == true
        if (ok) return existingPath!!.trimEnd('/') + "/"
        return (if (isVideo) "Movies" else "Pictures") + "/" + cleanAlbumName(albumName) + "/"
    }

    /** Pasta de uma [Media] do álbum [albumName], se algum item do tipo certo já está lá. */
    fun pathOfAlbum(items: List<Media>, bucketId: Long, isVideo: Boolean): String? =
        items.firstOrNull { it.bucketId == bucketId && it.isVideo == isVideo && it.relativePath.isNotBlank() }?.relativePath
            ?: items.firstOrNull { it.bucketId == bucketId && it.relativePath.isNotBlank() }?.relativePath

    const val CLEAN_DIR = "Pictures/Limpas/"
    const val RESTORE_PHOTOS = "Pictures/Restaurados/"
    const val RESTORE_VIDEOS = "Movies/Restaurados/"

    /** "foto.jpg" -> "foto_limpa.jpg". */
    fun cleanName(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) + "_limpa" + name.substring(dot) else name + "_limpa"
    }

    fun mimeOf(name: String, isVideo: Boolean): String = when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "heic" -> "image/heic"
        "heif" -> "image/heif"
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "3gp" -> "video/3gpp"
        "mov" -> "video/quicktime"
        else -> if (isVideo) "video/mp4" else "image/jpeg"
    }
}
