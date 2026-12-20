package app

import tasks.ByPriority
import tasks.Task
import tasks.counts

fun main() {
    val tasks = mutableListOf(Task("a", 1), Task("b", 3))
    val q = ByPriority(tasks)
    q.add(Task("c", 2))
    println(q.top().title)
    println(counts("todo"))
}
