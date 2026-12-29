package lib

// P-810: a library with context parameters: its header has them, and the inferred types with contexts
class Log(val tag: String) { fun add(s: String) = println("$tag $s") }

context(l: Log) fun work(n: Int): Int { l.add("work $n"); return n + 1 }
context(_: Log) fun outer(n: Int) = work(n) + 1
context(l: Log) val size: Int get() { l.add("size"); return 4 }
context(l: Log) inline fun around(f: context(Log) () -> Unit) { l.add("a"); f(l); l.add("b") }
context(c: Comparator<T>) fun <T> larger(a: T, b: T): T = if (c.compare(a, b) > 0) a else b

typealias Step = context(Log) (Int) -> Int
fun step(): Step = { work(it) }

// the header writes the inferred types
val next = step()
fun marks() = listOf<context(Log, Int) String.() -> Unit>({ work(length) }, { println(this) })
fun maybe(b: Boolean) = if (b) marks()[0] else null

interface Job { context(l: Log) fun run(n: Int): Int; context(l: Log) fun twice(n: Int) = run(n) + run(n) }
open class Base { context(l: Log) open fun two(s: String = "two") { l.add(s) } }
