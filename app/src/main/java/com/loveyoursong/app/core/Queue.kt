package com.loveyoursong.app.core

import kotlin.random.Random

/**
 * Fila de reprodução: ordem natural, modo aleatório e repetição.
 * Não conhece Android nem toca áudio — só decide qual item vem depois.
 */
class PlayQueue(
    paths: List<String> = emptyList(),
    startIndex: Int = 0,
    shuffle: Boolean = false,
    repeat: String = "off",
    private val rng: Random = Random.Default,
) {
    private val items = ArrayList<String>()
    private val order = ArrayList<Int>()
    private var position: Int = -1

    var shuffle: Boolean = shuffle
        private set
    var repeat: String = if (repeat in REPEAT_MODES) repeat else "off"
        private set

    init {
        setItems(paths, startIndex)
    }

    // -- consultas ---------------------------------------------------------
    val itemList: List<String> get() = items.toList()
    val orderList: List<Int> get() = order.toList()
    val count: Int get() = items.size

    val current: String?
        get() = if (position in order.indices) items[order[position]] else null

    val currentIndex: Int
        get() = if (position in order.indices) order[position] else -1

    fun hasNext(): Boolean {
        if (order.isEmpty()) return false
        if (position + 1 < order.size) return true
        return repeat == "all"
    }

    fun hasPrevious(): Boolean {
        if (order.isEmpty()) return false
        if (position > 0) return true
        return repeat == "all"
    }

    // -- montagem ----------------------------------------------------------
    /** Define a fila; `startIndex` aponta para a música que já está tocando. */
    fun setItems(paths: List<String>, startIndex: Int = 0) {
        items.clear()
        items.addAll(paths)
        if (items.isEmpty()) {
            order.clear()
            position = -1
            return
        }
        val start = startIndex.coerceIn(0, items.size - 1)
        if (shuffle) {
            val others = (0 until items.size).filter { it != start }.toMutableList()
            others.shuffle(rng)
            order.clear()
            order.add(start)
            order.addAll(others)
            position = 0
        } else {
            order.clear()
            order.addAll(0 until items.size)
            position = start
        }
    }

    private fun applyShuffle() {
        val currentItem = currentIndex
        if (items.isEmpty()) {
            order.clear()
            position = -1
            return
        }
        if (currentItem < 0) {
            val all = (0 until items.size).toMutableList()
            all.shuffle(rng)
            order.clear()
            order.addAll(all)
            position = 0
            return
        }
        val others = (0 until items.size).filter { it != currentItem }.toMutableList()
        others.shuffle(rng)
        order.clear()
        order.add(currentItem)
        order.addAll(others)
        position = 0
    }

    fun setShuffle(enabled: Boolean) {
        if (enabled == shuffle) return
        val naturalIndex = currentIndex
        shuffle = enabled
        if (enabled) {
            applyShuffle()
        } else {
            order.clear()
            order.addAll(0 until items.size)
            position = if (naturalIndex >= 0) naturalIndex else -1
        }
    }

    fun setRepeat(mode: String) {
        repeat = if (mode in REPEAT_MODES) mode else "off"
    }

    // -- navegação ---------------------------------------------------------
    /** Próxima música; com repetição `one` o fim natural repete a atual. */
    fun next(manual: Boolean = false): String? {
        if (order.isEmpty()) return null
        if (repeat == "one" && !manual) return current
        if (position + 1 < order.size) {
            position += 1
            return current
        }
        if (repeat == "all") {
            position = 0
            return current
        }
        return null
    }

    /** Música anterior; com repetição `all` volta ao fim da fila. */
    fun previous(): String? {
        if (order.isEmpty()) return null
        if (position > 0) {
            position -= 1
            return current
        }
        if (repeat == "all") {
            position = order.size - 1
            return current
        }
        return null
    }

    /** Posição (na ordem de reprodução) de um caminho, ou -1. */
    fun find(path: String): Int {
        val itemIndex = items.indexOf(path)
        if (itemIndex < 0) return -1
        return order.indexOf(itemIndex)
    }

    fun select(path: String): Boolean {
        if (order.isEmpty()) return false
        val itemIndex = items.indexOf(path)
        if (itemIndex < 0) return false
        if (order.indexOf(itemIndex) < 0) order.add(itemIndex)
        position = order.indexOf(itemIndex)
        return true
    }

    /** Usado pela fila para acrescentar um item descoberto depois (testes/uso interno). */
    internal fun appendItem(path: String) {
        items.add(path)
    }

    // -- edição da fila -----------------------------------------------------

    /** Chaves na ordem efetiva de reprodução (respeita aleatório e repetição). */
    fun orderedItems(): List<String> = order.mapNotNull { items.getOrNull(it) }

    /** Posição (na ordem de reprodução) da chave, ou -1. */
    fun orderIndexOf(path: String): Int {
        val itemIndex = items.indexOf(path)
        if (itemIndex < 0) return -1
        return order.indexOf(itemIndex)
    }

    /**
     * Coloca `path` imediatamente depois da faixa atual (ou inicia a fila vazia).
     * Devolve true se algo mudou.
     */
    fun addNext(path: String): Boolean {
        if (order.isNotEmpty() && path == current) return false
        var itemIndex = items.indexOf(path)
        if (itemIndex < 0) {
            items.add(path)
            itemIndex = items.size - 1
        }
        val currentItem = currentIndex
        val existingPos = order.indexOf(itemIndex)
        if (existingPos >= 0) order.removeAt(existingPos)
        val insertAt = if (currentItem >= 0) {
            val curPos = order.indexOf(currentItem)
            if (curPos >= 0) curPos + 1 else order.size
        } else 0
        order.add(insertAt.coerceIn(0, order.size), itemIndex)
        if (currentItem >= 0) {
            position = order.indexOf(currentItem)
        } else if (position < 0 || position >= order.size) {
            position = 0
        }
        return true
    }

    /** Move um item uma posição na ordem de reprodução (`delta` = -1 sobe, +1 desce). */
    fun moveKeyBy(path: String, delta: Int): Boolean {
        val from = orderIndexOf(path)
        if (from < 0 || delta == 0) return false
        return moveOrderPosition(from, (from + delta).coerceIn(0, order.size - 1))
    }

    /** Move o item da posição `fromPos` para `toPos` na ordem de reprodução. */
    fun moveOrderPosition(fromPos: Int, toPos: Int): Boolean {
        if (fromPos !in order.indices || toPos !in order.indices || fromPos == toPos) return false
        val currentItem = currentIndex
        val moving = order.removeAt(fromPos)
        order.add(toPos.coerceIn(0, order.size), moving)
        if (currentItem >= 0) position = order.indexOf(currentItem)
        return true
    }

    /** Remove uma chave da fila; a faixa atual não pode ser removida por aqui. */
    fun removeKey(path: String): Boolean {
        if (path == current) return false
        val before = items.size
        remove(path)
        return items.size != before
    }

    fun remove(path: String) {
        val itemIndex = items.indexOf(path)
        if (itemIndex < 0) return
        val playingItem = currentIndex
        items.removeAt(itemIndex)
        val reindexed = ArrayList<Int>(order.size)
        for (index in order) {
            if (index == itemIndex) continue
            reindexed.add(if (index > itemIndex) index - 1 else index)
        }
        order.clear()
        order.addAll(reindexed)
        if (order.isEmpty()) {
            position = -1
        } else if (playingItem == itemIndex) {
            position = minOf(position, order.size - 1)
        } else {
            val currentItem = if (playingItem > itemIndex) playingItem - 1 else playingItem
            position = order.indexOf(currentItem)
        }
    }
}
