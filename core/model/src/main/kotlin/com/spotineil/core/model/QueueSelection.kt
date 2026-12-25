package com.spotineil.core.model

/** Multi-select edits for the queue: selected items keep their relative order. */
fun <T> moveSelectedToTop(items: List<T>, selected: Set<Int>): List<T> {
    val (picked, rest) = items.withIndex().partition { it.index in selected }
    return (picked + rest).map { it.value }
}

fun <T> moveSelectedToEnd(items: List<T>, selected: Set<Int>): List<T> {
    val (picked, rest) = items.withIndex().partition { it.index in selected }
    return (rest + picked).map { it.value }
}

fun <T> removeSelected(items: List<T>, selected: Set<Int>): List<T> =
    items.filterIndexed { index, _ -> index !in selected }

/**
 * The `from -> to` index pairs that turn [size] items into [moveSelectedToTop] / [moveSelectedToEnd]
 * when fed one by one to the queue's single-item move (list.removeAt(from) then add(to, item)).
 * Invalid or empty selections give an empty list.
 */
fun selectedMoveSteps(size: Int, selected: Set<Int>, toEnd: Boolean): List<Pair<Int, Int>> {
    if (size <= 0) return emptyList()
    val valid = selected.filter { it in 0 until size }.toSet()
    if (valid.isEmpty()) return emptyList()
    val order = (0 until size).toList()
    val target = if (toEnd) moveSelectedToEnd(order, valid) else moveSelectedToTop(order, valid)
    val current = order.toMutableList()
    val steps = mutableListOf<Pair<Int, Int>>()
    for (position in target.indices) {
        val wanted = target[position]
        val at = current.indexOf(wanted)
        if (at == position) continue
        steps += at to position
        current.add(position, current.removeAt(at))
    }
    return steps
}
