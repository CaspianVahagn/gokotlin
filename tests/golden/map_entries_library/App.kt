package app

import lib.*

class Key<V>(val value: V)

fun numbers(shift: Int): Map<Int, String> { val m = mutableMapOf<Int, String>(); for (i in 0 until 40) { val k = (i + shift) % 40; m[k] = "v$k" }; return m }

fun main() {
    val m = numbers(0)
    val n = numbers(7)
    println(entriesOf(m) == entriesOf(n))
    println(held(m) == n.entries)
    println(Holder(m).es == Holder(n).es)
    println(size(entriesOf(m)) + size(held(n)))
    println(listOf(Key(entriesOf(m)), Key(Holder(n).es), Key(n.entries)).let { it[0].value == it[1].value && it[1].value == it[2].value })
}
