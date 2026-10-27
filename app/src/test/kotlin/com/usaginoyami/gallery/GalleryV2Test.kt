package com.usaginoyami.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryV2Test {
    private fun m(id: Long, t: Long, bucket: String = "Camera", bid: Long = 1) = Media(id, "content://x/$id", false, "f$id", t, bid, bucket)

    @Test fun foldersGroupedCameraFirst() {
        val rows = FolderLogic.sectionsByFolder(listOf(m(1, 900, "Screenshots", 2), m(2, 800), m(3, 700, "Screenshots", 2)))
        assertEquals(listOf("Camera · 1", "Screenshots · 2"), rows.filterIsInstance<GridRow.Header>().map { it.label })
    }

    @Test fun destinationPaths() {
        assertEquals("Pictures/Viagem/", FolderLogic.destination(false, "Viagem", null))
        assertEquals("Movies/Viagem/", FolderLogic.destination(true, "Viagem", null))
        assertEquals("DCIM/Camera/", FolderLogic.destination(true, "Camera", "DCIM/Camera/"))
        assertEquals("Movies/Viagem/", FolderLogic.destination(true, "Viagem", "Download/Viagem/"))
        assertEquals("a b", FolderLogic.cleanAlbumName(" ..a/b?* "))
    }

    @Test fun indexRoundTrip() {
        val a = PrivateItem(-1, "p1.jpg", "a\tb\\c.jpg", 5, false, 10, 20, 0, 99, "Camera")
        val b = PrivateItem(-2, "p2.mp4", "v.mp4", 6, true, 1, 2, 3000, 5, "")
        assertEquals(listOf(a, b), PrivateIndex.decode(PrivateIndex.encode(listOf(a, b))))
        assertEquals(-3L, PrivateIndex.nextId(listOf(a, b)))
    }

    @Test fun pinHashAndGate() {
        val salt = Pin.newSalt()
        val h = Pin.hash("4321", salt)
        assertTrue(Pin.verify("4321", salt, h))
        assertFalse(Pin.verify("4322", salt, h))
        var g = GateState()
        repeat(5) { g = PinGate.attempt(g, false, 1000) }
        assertEquals(30_000L, PinGate.remainingMs(g, 1000))
        assertEquals(g, PinGate.attempt(g, true, 1001))
        assertEquals(GateState(), PinGate.attempt(g, true, 40_000))
    }

    @Test fun stripperRejectsUnknownAndTruncated() {
        assertNull(MetadataStripper.strip("RIFFxxxxWEBPVP8 ".toByteArray()))
        assertNull(MetadataStripper.strip(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte(), 0, 99)))
    }

    @Test fun stripperDropsCommentAndKeepsImageData() {
        val com = "segredo".toByteArray()
        val jpg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xFE.toByte(), 0, (com.size + 2).toByte()) + com +
            byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0, 2, 1, 2, 3, 0xFF.toByte(), 0xD9.toByte())
        val out = MetadataStripper.strip(jpg)
        assertNotNull(out)
        assertFalse(String(out!!, Charsets.ISO_8859_1).contains("segredo"))
        assertTrue(out.size == jpg.size - com.size - 4)
    }
}
