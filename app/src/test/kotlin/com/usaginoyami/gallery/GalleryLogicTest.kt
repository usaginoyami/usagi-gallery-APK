package com.usaginoyami.gallery

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryLogicTest {
    private val zone = ZoneId.of("America/Sao_Paulo")
    private fun ms(y: Int, mo: Int, d: Int, h: Int = 12) = ZonedDateTime.of(y, mo, d, h, 0, 0, 0, zone).toInstant().toEpochMilli()
    private fun m(id: Long, t: Long, bucket: String = "Camera", bid: Long = 1, video: Boolean = false) =
        Media(id, "content://x/$id", video, "f$id", t, bid, bucket)

    private val now = ms(2026, 10, 14)

    @Test
    fun groupsByDayWithFriendlyLabels() {
        val items = GalleryLogic.sortNewestFirst(
            listOf(m(1, ms(2026, 10, 14, 9)), m(2, ms(2026, 10, 14, 8)), m(3, ms(2026, 10, 13)), m(4, ms(2026, 10, 10)),
                m(5, ms(2026, 3, 2)), m(6, ms(2025, 12, 25))),
        )
        val rows = GalleryLogic.sections(items, now, zone)
        val headers = rows.filterIsInstance<GridRow.Header>().map { it.label }
        assertEquals(listOf("Hoje", "Ontem", "Sábado", "2 de março", "25 de dezembro de 2025"), headers)
        assertEquals(6, rows.count { it is GridRow.Cell })
        assertEquals(setOf(1L, 2L), GalleryLogic.idsOfDay(rows, 0))
    }

    @Test
    fun albumsPutCameraFirst() {
        val items = listOf(
            m(1, ms(2026, 10, 14), "Screenshots", 2),
            m(2, ms(2026, 10, 1), "Camera", 1),
            m(3, ms(2026, 10, 2), "Camera", 1, video = true),
            m(4, ms(2026, 10, 5), "WhatsApp Images", 3),
        )
        val albums = GalleryLogic.albums(items)
        assertEquals(listOf("Camera", "Screenshots", "WhatsApp Images"), albums.map { it.name })
        assertEquals(2, albums[0].count)
        assertEquals(1, albums[0].videos)
        assertEquals(3L, albums[0].cover.id)
    }

    @Test
    fun formats() {
        assertEquals("0:05", GalleryLogic.formatDuration(4600))
        assertEquals("2:05", GalleryLogic.formatDuration(125_000))
        assertEquals("1:02:05", GalleryLogic.formatDuration(3_725_000))
        assertEquals("512 B", GalleryLogic.formatSize(512))
        assertEquals("1,5 KB", GalleryLogic.formatSize(1536))
        assertEquals("3,0 MB", GalleryLogic.formatSize(3L * 1024 * 1024))
    }

    @Test
    fun selectionAndRemoval() {
        assertEquals(setOf(1L), GalleryLogic.toggle(emptySet(), 1))
        assertTrue(GalleryLogic.toggle(setOf(1L), 1).isEmpty())
        assertEquals(listOf(2L), GalleryLogic.without(listOf(m(1, 1), m(2, 2)), setOf(1L)).map { it.id })
    }
}
