package app

import lib.Node
import lib.Part
import lib.Recipe
import lib.Section
import lib.around
import lib.build
import lib.header
import lib.safe
import lib.text
import lib.walk

class Text(val s: String) : Part { override suspend fun SequenceScope<String>.lines(depth: Int) { yield(" ".repeat(depth) + s) } }
class Twice(t: String, vararg p: Part) : Section(t, *p) { override suspend fun SequenceScope<String>.lines(depth: Int) { yield("twice"); inner(depth) }
    private suspend fun SequenceScope<String>.inner(depth: Int) { for (p in parts) with(p) { lines(depth); lines(depth) } } }
fun <T> show(name: String, s: Sequence<T>) = println("$name ${s.toList()} ${s.take(1).toList()} ${s.take(3).toList()}")

fun main() {
    val t = Node(4, Node(2, Node(1), Node(3)), Node(6))
    show("walk", sequence { walk(t); yield(0) })
    show("header", sequence { val n = header("abc"); yield("$n") })
    show("around", sequence { around(1, 9) { walk(Node(5)) } })
    show("safe", sequence { safe(); safe(1); try { safe(5) } catch (e: Exception) { println("WRONG") } })
    try { for (x in sequence { safe() }) if (x == 1) throw IllegalStateException("consumer") } catch (e: IllegalStateException) { println(e.message) }
    show("text", Section("a", Text("b"), Section("c", Text("d")), Twice("e", Text("f"))).text())
    show("build", build(3) { yield(it); if (it == 1) yield(it * 10) })
    show("recipe", Recipe { yield("x"); yieldAll(listOf("y", "z")) }.make())
}
