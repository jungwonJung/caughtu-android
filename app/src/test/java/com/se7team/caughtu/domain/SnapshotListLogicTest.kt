package com.se7team.caughtu.domain

import com.se7team.caughtu.data.model.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SnapshotListLogicTest {
    private val a = Snapshot(id = "a", label = "June check", note = "after cleanup", typeName = "Weekly check", exportedAt = 100, createdAt = 1)
    private val b = Snapshot(id = "b", label = "Before trip", note = "", typeName = "Monthly check", exportedAt = 200, createdAt = 2)
    private val c = Snapshot(id = "c", label = "Same day", note = "", typeName = "Weekly check", exportedAt = 200, createdAt = 3)

    @Test fun sort_newestExportFirst_tiesBrokenByNewestCreation() {
        val sorted = SnapshotListLogic.sortNewestFirst(listOf(a, b, c))
        assertEquals(listOf("c", "b", "a"), sorted.map { it.id })
    }

    @Test fun search_ignoresCase_andLooksInLabelNoteAndType() {
        val items = listOf(a, b)
        assertEquals(listOf(a), SnapshotListLogic.filter(items, "JUNE"))
        assertEquals(listOf(a), SnapshotListLogic.filter(items, "Cleanup"))
        assertEquals(listOf(b), SnapshotListLogic.filter(items, "monthly"))
    }

    @Test fun search_blankQuery_returnsEverything() {
        val result = SnapshotListLogic.filter(listOf(a, b), "   ")
        assertEquals(listOf(a, b), result)
    }

    @Test fun emptyState_emptyListAndNoResultsHaveDifferentMessages_andNoneWhenItemsShown() {
        val empty = SnapshotListLogic.emptyMessage(totalCount = 0, shownCount = 0, query = "")
        val noHits = SnapshotListLogic.emptyMessage(totalCount = 3, shownCount = 0, query = "zzz")
        assertNotEquals(empty, noHits)
        assertEquals(true, noHits!!.contains("zzz"))
        assertNull(SnapshotListLogic.emptyMessage(totalCount = 3, shownCount = 2, query = "a"))
    }
}
