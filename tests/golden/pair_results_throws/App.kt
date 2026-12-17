package app

import kotlinx.coroutines.runBlocking
import lib.Invalid
import lib.Parser
import lib.again
import lib.entryOf
import lib.fetch
import lib.fetchEntry
import lib.firstAnd
import lib.nodeOf
import lib.parsePair
import lib.parseTriple
import lib.sameSum
import lib.tripleOf

// P-363: Kotlin code of another package calls the wrappers: `k, v := rt.MustValues2(lib.ParsePair(s))` throws the error again; a use that keeps the pair makes it
// around the values (`rt.MakePair(rt.MustValues2(...))`, nullable `rt.MakePairNil1` / `rt.MakePairOk`)

fun describe(s: String): String {
    val (node, len) = nodeOf(s) ?: return "no node"
    return "${node.name()} $len"
}

fun entries(xs: List<String>): String {
    val sb = StringBuilder()
    for (x in xs) {
        val (k, v) = entryOf(x) ?: continue
        sb.append("$k:$v ")
    }
    return sb.toString()
}

// an `if` whose branches call the wrappers (P-366)
fun pick(c: Boolean, s: String): Int {
    val (_, v) = if (c) parsePair(s) else again(s)
    return v
}

// `return g()` of a wrapper of another package with the same Go results: `return rt.MustValues2(lib.ParsePair(s))`, the `ok` form `rt.MustValues3`
fun relay(s: String): Pair<String, Int> = parsePair(s)
fun relayEntry(s: String): Pair<String, Int>? = entryOf(s)
suspend fun relayFetch(s: String): Pair<String, Int> = fetch(s)

fun main() {
    val (k, v) = parsePair("a=1")
    println("$k $v")
    println(parsePair("b=2"))
    println(parsePair("c=3").second)
    val (t1, t2, t3) = parseTriple("d=4")
    println("$t1 $t2 $t3")
    println(parseTriple("e=0"))
    try {
        parsePair("bad")
    } catch (e: Invalid) {
        println("caught ${e.message}")
    }
    println(describe("xy"))
    println(describe(""))
    try {
        describe("!")
    } catch (e: Invalid) {
        println("caught ${e.message}")
    }
    println(nodeOf("z")?.second)
    println(entries(listOf("a=1", "", "b=2")))
    println(entryOf(""))
    println(entryOf("q=9"))
    println(tripleOf("t=5"))
    println(tripleOf(""))
    val (first, n) = firstAnd(listOf("x", "y"), 2)
    println("$first $n")
    try {
        firstAnd(emptyList<Int>(), 0)
    } catch (e: Invalid) {
        println("caught ${e.message}")
    }
    val parser = Parser('/')
    val (left, right) = parser.split("go/kotlin")
    println("$left|$right")
    try {
        parser.split("nothing")
    } catch (e: Invalid) {
        println("caught ${e.message}")
    }
    println(pick(true, "p=7"))
    println(pick(false, "p=8"))
    println(again("g=6"))
    val (rk, rv) = relay("r=1")
    println("$rk $rv")
    println(relayEntry(""))
    val (ek2, ev2) = relayEntry("e=2") ?: return
    println("$ek2 $ev2")
    try {
        relay("none")
    } catch (e: Invalid) {
        println("caught ${e.message}")
    }
    runBlocking {
        val (xk, xv) = relayFetch("x=10")
        println("$xk $xv")
        val (fk, fv) = fetch("f=11")
        println("$fk $fv")
        println(fetchEntry("h=12"))
        println(fetchEntry(""))
        val (ek, ev) = fetchEntry("i=13") ?: return@runBlocking
        println("$ek $ev")
        try {
            fetch("broken")
        } catch (e: Invalid) {
            println("caught ${e.message}")
        }
    }
    println(sameSum(listOf("a=1", "b", "c=20")))
}
