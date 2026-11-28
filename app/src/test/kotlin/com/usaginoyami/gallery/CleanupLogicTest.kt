package com.usaginoyami.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CleanupLogicTest {
    private fun m(id: Long, size: Long, t: Long = id, video: Boolean = false, w: Int = 10, h: Int = 10) =
        Media(id, "content://x/$id", video, "f$id", t, 1, "Camera", size = size, width = w, height = h)

    @Test fun candidatesNeedSameSizeAndDimensions() {
        val items = listOf(m(1, 100), m(2, 100), m(3, 100, w = 11), m(4, 200), m(5, 0), m(6, 0))
        val c = CleanupLogic.candidateGroups(items)
        assertEquals(1, c.size)
        assertEquals(setOf(1L, 2L), c[0].map { it.id }.toSet())
    }

    @Test fun keepsOldestAndSelectsTheRest() {
        val a = m(1, 100, t = 500); val b = m(2, 100, t = 100); val c = m(3, 100, t = 300)
        val groups = CleanupLogic.groupsFromHashes(listOf(listOf(a, b, c)), mapOf(1L to "x", 2L to "x", 3L to "x"))
        assertEquals(1, groups.size)
        assertEquals(2L, groups[0].keep.id)
        assertEquals(200L, groups[0].reclaimable)
        assertEquals(setOf(1L, 3L), CleanupLogic.defaultSelection(groups))
    }

    @Test fun differentHashesAreNotDuplicates() {
        val groups = CleanupLogic.groupsFromHashes(listOf(listOf(m(1, 100), m(2, 100))), mapOf(1L to "x", 2L to "y"))
        assertTrue(groups.isEmpty())
    }

    @Test fun missingHashIsIgnored() {
        val groups = CleanupLogic.groupsFromHashes(listOf(listOf(m(1, 100), m(2, 100), m(3, 100))), mapOf(1L to "x", 2L to "x"))
        assertEquals(setOf(1L, 2L), groups[0].items.map { it.id }.toSet())
    }

    @Test fun neverSelectWholeGroup() {
        val groups = CleanupLogic.groupsFromHashes(listOf(listOf(m(1, 100), m(2, 100))), mapOf(1L to "x", 2L to "x"))
        assertTrue(CleanupLogic.canSelect(groups, emptySet(), 2))
        assertFalse(CleanupLogic.canSelect(groups, setOf(2L), 1))
    }

    @Test fun largestSortedAndFiltered() {
        val items = listOf(m(1, 10), m(2, 500, video = true), m(3, 300))
        assertEquals(listOf(2L, 3L, 1L), CleanupLogic.largest(items, CleanupLogic.Kind.ALL).map { it.id })
        assertEquals(listOf(2L), CleanupLogic.largest(items, CleanupLogic.Kind.VIDEOS).map { it.id })
        assertEquals(810L, CleanupLogic.totalSize(items))
    }
}
