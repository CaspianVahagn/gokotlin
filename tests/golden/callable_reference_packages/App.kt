package app

import lib.Reader
import lib.Vec
import lib.count
import lib.limit
import lib.parse
import lib.run
import lib.same
import lib.scaled
import lib.touch

// P-661: the callable references to declarations of another package; a `@Throws` function is a lambda that throws the error of the Go function again.
fun <A, B> on(a: A, f: (A) -> B): B = f(a)

fun main() {
    println(listOf("a", "bc").map(::parse))
    val r = Reader(10)
    println(listOf("a", "bc").map(r::read))
    println(on("abc", r::read))
    try { on("", ::parse) } catch (e: IllegalArgumentException) { println(e.message) }
    try { on("", r::read) } catch (e: IllegalArgumentException) { println(e.message) }
    println(listOf(1).map(Reader::of).map(Reader::base))
    val v = Vec(2)
    println(listOf(1, 2).map(v::scaled))
    println(listOf(1, 2).map(v::tag))
    println(listOf(4, 5).map(::Vec))
    println(run(::limit))
    listOf(1, 2).forEach(::touch)
    println(run(::count))
    listOf(5).forEach(::touch)
    println(run(::count))
    println(listOf(1).map(::same))
}
