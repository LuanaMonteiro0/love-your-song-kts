package com.loveyoursong.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QueueEditTest {

    @Test
    fun orderedItemsAndAddNextFollowCurrent() {
        val queue = PlayQueue(listOf("a", "b", "c", "d"), 0, false, "off", Random(1))
        assertEquals(listOf("a", "b", "c", "d"), queue.orderedItems())
        assertEquals(0, queue.orderIndexOf("a"))
        assertEquals(3, queue.orderIndexOf("d"))
        assertEquals(-1, queue.orderIndexOf("x"))

        assertTrue(queue.addNext("d"))
        assertEquals(listOf("a", "d", "b", "c"), queue.orderedItems())
        assertEquals("a", queue.current)
        assertEquals("d", queue.next())

        assertFalse(queue.addNext("d")) // já é a faixa atual
        assertTrue(queue.addNext("e"))
        assertEquals("d", queue.current)
        assertEquals("e", queue.next())
    }

    @Test
    fun moveKeyByReordersWithoutChangingCurrent() {
        val queue = PlayQueue(listOf("a", "b", "c", "d"), 1, false, "off", Random(1))
        assertEquals("b", queue.current)
        assertTrue(queue.moveKeyBy("d", -1))
        assertEquals(listOf("a", "b", "d", "c"), queue.orderedItems())
        assertEquals("b", queue.current)
        assertTrue(queue.moveKeyBy("b", -1))
        assertEquals(listOf("b", "a", "d", "c"), queue.orderedItems())
        assertEquals("b", queue.current)
        assertFalse(queue.moveKeyBy("b", -1)) // já está no topo
        assertFalse(queue.moveKeyBy("c", +1)) // já está no fim
        assertFalse(queue.moveKeyBy("nao-existe", 1))
        assertFalse(queue.moveKeyBy("a", 0))
    }

    @Test
    fun removeKeyNeverRemovesCurrent() {
        val queue = PlayQueue(listOf("a", "b", "c"), 0, false, "off", Random(1))
        assertFalse(queue.removeKey("a"))
        assertEquals(listOf("a", "b", "c"), queue.orderedItems())
        assertTrue(queue.removeKey("c"))
        assertEquals(listOf("a", "b"), queue.orderedItems())
        assertFalse(queue.removeKey("c"))
        assertEquals("a", queue.current)
        assertEquals("b", queue.next())
    }

    @Test
    fun reorderWithShuffleKeepsOrderListConsistent() {
        val queue = PlayQueue(listOf("a", "b", "c", "d"), 2, true, "off", Random(3))
        val beforeCurrent = queue.current
        val orderBefore = queue.orderedItems()
        assertEquals(4, orderBefore.size)
        val itemToMove = orderBefore.firstOrNull { it != beforeCurrent }!!
        val pos = orderBefore.indexOf(itemToMove)
        val target = if (pos < orderBefore.size - 1) pos + 1 else pos - 1
        assertTrue(queue.moveOrderPosition(pos, target))
        assertEquals(beforeCurrent, queue.current)
        assertEquals(orderBefore.size, queue.orderedItems().size)
        assertEquals(orderBefore.toSet(), queue.orderedItems().toSet())
        assertFalse(queue.moveOrderPosition(-1, 2))
        assertFalse(queue.moveOrderPosition(0, 0))
    }
}
