package com.hatifpro.companion

import com.hatifpro.companion.data.BoxPick
import com.hatifpro.companion.data.BoxRow
import com.hatifpro.companion.data.boxContents
import com.hatifpro.companion.data.boxNameOrder
import com.hatifpro.companion.data.boxTake
import com.hatifpro.companion.data.boxesWithStock
import org.junit.Assert.assertEquals
import org.junit.Test

class BoxesTest {
    private val rows = listOf(BoxRow("34", 2.0, 2.0), BoxRow("12", 3.0, 1.0), BoxRow("7", 0.0, 0.0))

    @Test fun takesInPosOrder() {
        assertEquals(listOf(BoxPick("12", 3.0, 0.0), BoxPick("34", 1.0, 1.0)), boxTake(rows, 4.0))
        assertEquals(listOf(BoxPick("12", 2.0, 1.0)), boxTake(rows, 2.0))
    }

    @Test fun takesNoMoreThanThereIs() {
        assertEquals(listOf(BoxPick("12", 3.0, 0.0), BoxPick("34", 2.0, 0.0)), boxTake(rows, 9.0))
        assertEquals(emptyList<BoxPick>(), boxTake(rows, 0.0))
        assertEquals(emptyList<BoxPick>(), boxTake(null, 3.0))
        // Like the desktop: whole pieces only.
        assertEquals(listOf(BoxPick("12", 1.0, 2.0)), boxTake(rows, 1.7))
    }

    @Test fun stockOnlyInPosOrder() {
        assertEquals(listOf("12", "34"), boxesWithStock(rows).map { it.box })
    }

    @Test fun naturalBoxOrder() {
        assertEquals(listOf("2", "10", "A2", "A10", "b"), listOf("A10", "10", "b", "2", "A2").sortedWith(boxNameOrder))
    }

    @Test fun contentsPerBox() {
        val c = boxContents(mapOf("p1" to rows, "p2" to listOf(BoxRow("12", 5.0, 1.0)), "p3" to listOf(BoxRow("9", 1.0, 1.0))))
        assertEquals(listOf("9", "12", "34"), c.map { it.box })
        assertEquals(8.0, c[1].pieces, 0.0)
        assertEquals(2, c[1].items.size)
    }
}
