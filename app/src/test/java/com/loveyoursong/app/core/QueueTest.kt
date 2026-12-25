package com.loveyoursong.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QueueTest {

    private fun makeQueue(
        paths: List<String> = listOf("a", "b", "c", "d"),
        start: Int = 0,
        shuffle: Boolean = false,
        repeat: String = "off",
        seed: Int = 7,
    ) = PlayQueue(paths, start, shuffle, repeat, Random(seed))

    @Test
    fun naturalNextPreviousAndBounds() {
        val queue = makeQueue(start = 1)
        assertEquals("b", queue.current)
        assertEquals("c", queue.next())
        assertEquals("d", queue.next())
        assertNull(queue.next())
        assertEquals("d", queue.current)
        assertEquals("c", queue.previous())
        assertEquals("b", queue.previous())
        assertEquals("a", queue.previous())
        assertNull(queue.previous())
        assertEquals("a", queue.current)
        assertTrue(queue.hasNext())
        assertFalse(queue.hasPrevious())
    }

    @Test
    fun repeatAllWrapsBothWays() {
        val queue = makeQueue(start = 3, repeat = "all")
        assertEquals("a", queue.next())
        assertEquals("d", queue.previous())
        assertTrue(queue.hasNext())
        assertTrue(queue.hasPrevious())
    }

    @Test
    fun repeatOneOnlyOnNaturalEnd() {
        val queue = makeQueue(start = 1, repeat = "one")
        assertEquals("b", queue.next())
        assertEquals("c", queue.next(manual = true))
    }

    @Test
    fun shuffleKeepsCurrentAndVisitsEveryone() {
        val queue = makeQueue(start = 2, shuffle = true)
        assertEquals("c", queue.current)
        val visited = arrayListOf(queue.current!!)
        while (queue.hasNext()) visited.add(queue.next()!!)
        assertEquals(listOf("a", "b", "c", "d"), visited.sorted())
        assertEquals(4, visited.size)
        assertNull(queue.next())
    }

    @Test
    fun toggleShufflePreservesCurrentTrack() {
        val queue = makeQueue(start = 1)
        queue.setShuffle(true)
        assertEquals("b", queue.current)
        assertEquals(listOf(0, 1, 2, 3), queue.orderList.sorted())
        queue.setShuffle(false)
        assertEquals("b", queue.current)
        assertEquals(listOf(0, 1, 2, 3), queue.orderList)
        assertEquals("c", queue.next())
    }

    @Test
    fun selectFindAndAppendAfterShuffle() {
        val queue = makeQueue(start = 0, shuffle = true, seed = 1)
        assertTrue(queue.find("c") >= 0)
        assertTrue(queue.select("c"))
        assertEquals("c", queue.current)
        assertFalse(queue.select("nao-existe"))
        queue.appendItem("e")
        queue.select("e")
        assertEquals("e", queue.current)
    }

    @Test
    fun removeCurrentAndOthers() {
        val queue = makeQueue(start = 1)
        queue.remove("a")
        assertEquals(listOf("b", "c", "d"), queue.itemList)
        assertEquals("b", queue.current)
        queue.next()
        queue.remove("b")
        assertEquals("c", queue.current)
        assertEquals(listOf("c", "d"), queue.itemList)
        queue.remove("c")
        assertEquals("d", queue.current)
        assertEquals(listOf("d"), queue.itemList)
        queue.remove("nao-existe")
        assertEquals(1, queue.count)
    }

    @Test
    fun emptyQueue() {
        val queue = PlayQueue()
        assertNull(queue.current)
        assertNull(queue.next())
        assertNull(queue.previous())
        assertEquals(-1, queue.find("a"))
        assertFalse(queue.select("a"))
        queue.setShuffle(true)
        assertNull(queue.current)
        queue.remove("a")
        assertEquals(0, queue.count)
    }
}
