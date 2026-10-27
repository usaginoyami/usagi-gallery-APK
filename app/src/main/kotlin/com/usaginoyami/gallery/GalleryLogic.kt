package com.usaginoyami.gallery

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Uma foto ou vídeo da galeria. [uri] é o content:// do MediaStore, guardado como texto pra manter este arquivo testável na JVM. */
data class Media(
    val id: Long,
    val uri: String,
    val isVideo: Boolean,
    val name: String,
    val takenMs: Long,
    val bucketId: Long,
    val bucket: String,
    val durationMs: Long = 0,
    val size: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    /** Pasta dentro do armazenamento, ex.: "Pictures/Screenshots/" (vazio se o Android não informou). */
    val relativePath: String = "",
)

data class Album(val bucketId: Long, val name: String, val count: Int, val videos: Int, val cover: Media)

/** Linha da grade: cabeçalho de dia ou uma foto/vídeo. */
sealed interface GridRow {
    data class Header(val label: String, val key: String) : GridRow
    data class Cell(val media: Media) : GridRow
}

/** Regras da galeria em Kotlin puro (testáveis sem Android). */
object GalleryLogic {

    private val months = listOf(
        "janeiro", "fevereiro", "março", "abril", "maio", "junho",
        "julho", "agosto", "setembro", "outubro", "novembro", "dezembro",
    )
    private val weekdays = listOf("segunda", "terça", "quarta", "quinta", "sexta", "sábado", "domingo")

    /** Mais novas primeiro (desempate pelo id, pra ordem ser estável). */
    fun sortNewestFirst(items: List<Media>): List<Media> =
        items.sortedWith(compareByDescending<Media> { it.takenMs }.thenByDescending { it.id })

    /** Álbuns = pastas do MediaStore. A Câmera vem primeiro; o resto, pelo item mais novo. */
    fun albums(items: List<Media>): List<Album> {
        val newestFirst = sortNewestFirst(items)
        return newestFirst
            .groupBy { it.bucketId }
            .map { (id, list) ->
                Album(
                    bucketId = id,
                    name = list.first().bucket.ifBlank { "Sem nome" },
                    count = list.size,
                    videos = list.count { it.isVideo },
                    cover = list.first(),
                )
            }
            .sortedWith(
                compareByDescending<Album> { isCamera(it.name) }
                    .thenByDescending { it.cover.takenMs },
            )
    }

    fun isCamera(name: String): Boolean = name.trim().lowercase().let { it == "camera" || it == "câmera" }

    /** Agrupa por dia, com um cabeçalho antes de cada dia. [items] já deve estar do mais novo pro mais antigo. */
    fun sections(items: List<Media>, nowMs: Long, zone: ZoneId): List<GridRow> {
        val today = LocalDate.now(java.time.Clock.fixed(Instant.ofEpochMilli(nowMs), zone))
        val rows = ArrayList<GridRow>(items.size + 32)
        var lastDay: LocalDate? = null
        for (m in items) {
            val day = Instant.ofEpochMilli(m.takenMs).atZone(zone).toLocalDate()
            if (day != lastDay) {
                rows += GridRow.Header(dayLabel(day, today), day.toString())
                lastDay = day
            }
            rows += GridRow.Cell(m)
        }
        return rows
    }

    fun dayLabel(day: LocalDate, today: LocalDate): String {
        val diff = today.toEpochDay() - day.toEpochDay()
        return when {
            diff == 0L -> "Hoje"
            diff == 1L -> "Ontem"
            diff in 2..6 -> weekdays[day.dayOfWeek.value - 1].replaceFirstChar { it.uppercase() }
            day.year == today.year -> "${day.dayOfMonth} de ${months[day.monthValue - 1]}"
            else -> "${day.dayOfMonth} de ${months[day.monthValue - 1]} de ${day.year}"
        }
    }

    /** ids das fotos/vídeos do dia do cabeçalho em [headerIndex] (pra "selecionar o dia inteiro"). */
    fun idsOfDay(rows: List<GridRow>, headerIndex: Int): Set<Long> {
        val out = LinkedHashSet<Long>()
        var i = headerIndex + 1
        while (i < rows.size) {
            val row = rows[i]
            if (row is GridRow.Cell) out += row.media.id else break
            i++
        }
        return out
    }

    fun toggle(selected: Set<Long>, id: Long): Set<Long> = if (id in selected) selected - id else selected + id

    /** 125 -> "2:05"; 3725000 -> "1:02:05". */
    fun formatDuration(ms: Long): String {
        val total = (ms.coerceAtLeast(0) + 500) / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
    }

    /** 1536 -> "1,5 KB" (vírgula, como no Brasil). */
    fun formatSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = listOf("KB", "MB", "GB", "TB")
        var value = bytes / 1024.0
        var unit = 0
        while (value >= 1024 && unit < units.size - 1) {
            value /= 1024
            unit++
        }
        return String.format(Locale.ROOT, "%.1f %s", value, units[unit]).replace('.', ',')
    }

    fun dateTimeLabel(ms: Long, zone: ZoneId): String {
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        return String.format(Locale.ROOT, "%d de %s de %d, %02d:%02d", t.dayOfMonth, months[t.monthValue - 1], t.year, t.hour, t.minute)
    }

    /** Remove da lista o que já foi para a lixeira (a tela atualiza na hora, antes de reconsultar o MediaStore). */
    fun without(items: List<Media>, ids: Set<Long>): List<Media> = items.filterNot { it.id in ids }
}
