package com.spotineil.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueSelectionTest {

    @Test
    fun `move selected to top keeps relative order`() {
        assertEquals(listOf("c", "e", "a", "b", "d"), moveSelectedToTop(listOf("a", "b", "c", "d", "e"), setOf(4, 2)))
    }

    @Test
    fun `move selected to end keeps relative order`() {
        assertEquals(listOf("b", "d", "a", "c", "e"), moveSelectedToEnd(listOf("a", "b", "c", "d", "e"), setOf(0, 2, 4)))
    }

    @Test
    fun `remove selected`() {
        assertEquals(listOf("a", "d"), removeSelected(listOf("a", "b", "c", "d"), setOf(1, 2, 9)))
    }

    private fun applySteps(size: Int, steps: List<Pair<Int, Int>>): List<Int> {
        val list = (0 until size).toMutableList()
        steps.forEach { (from, to) -> list.add(to, list.removeAt(from)) }
        return list
    }

    @Test
    fun `move steps to top match the list helper`() {
        val items = (0 until 7).toList()
        for (sel in listOf(setOf(2, 5), setOf(0), setOf(6), setOf(1, 3, 4), setOf(0, 1, 2))) {
            assertEquals(moveSelectedToTop(items, sel), applySteps(7, selectedMoveSteps(7, sel, toEnd = false)))
        }
    }

    @Test
    fun `move steps to end match the list helper`() {
        val items = (0 until 7).toList()
        for (sel in listOf(setOf(2, 5), setOf(0), setOf(6), setOf(1, 3, 4), setOf(0, 1, 2))) {
            assertEquals(moveSelectedToEnd(items, sel), applySteps(7, selectedMoveSteps(7, sel, toEnd = true)))
        }
    }

    @Test
    fun `invalid or empty selections give no steps`() {
        assertTrue(selectedMoveSteps(5, emptySet(), toEnd = false).isEmpty())
        assertTrue(selectedMoveSteps(5, setOf(5, 99, -1), toEnd = true).isEmpty())
        assertTrue(selectedMoveSteps(0, setOf(0), toEnd = false).isEmpty())
    }
}
