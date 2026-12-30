import kotlinx.coroutines.channels.*
import kotlinx.coroutines.runBlocking

// P-861: two results of a channel are equal when they hold equal values, are both a failure, or are closed with equal causes.
class Id(val n: Int)
class Mod(val n: Int) {
    override fun equals(other: Any?) = other is Mod && n % 10 == other.n % 10
    override fun hashCode() = n % 10
}
class Code(val n: Int) : RuntimeException("code $n") {
    override fun equals(other: Any?) = other is Code && n == other.n
    override fun hashCode() = n
}
val log = mutableListOf<String>()
class Loud(val n: Int) {
    override fun equals(other: Any?): Boolean { log.add("equals"); return other is Loud && n == other.n }
    override fun hashCode(): Int { log.add("hash"); return n }
    override fun toString(): String { log.add("text"); return "Loud" }
}
data class Reply(val name: String, val result: ChannelResult<Int>?)
data class Box<T>(val result: ChannelResult<T>)

fun <T> value(v: T): ChannelResult<T> {
    val ch = Channel<T>(1)
    ch.trySend(v)
    return ch.tryReceive()
}
fun <T> failed(): ChannelResult<T> = Channel<T>(1).tryReceive()
fun <T> closed(cause: Throwable? = null): ChannelResult<T> {
    val ch = Channel<T>(1)
    ch.close(cause)
    return ch.tryReceive()
}

fun <T> same(a: T, b: T) = a == b
fun sameAny(a: Any?, b: Any?) = a == b && a.hashCode() == b.hashCode()
fun <T> show(name: String, a: ChannelResult<T>, b: ChannelResult<T>) {
    println("$name: ${a == b} ${a != b} ${same(a, b)} ${sameAny(a, b)} ${a in listOf(b)} ${listOf(a) == listOf(b)}")
}

fun values() {
    show("equal ints", value(300), value(300))
    show("other ints", value(1), value(2))
    show("NaN", value(Double.NaN), value(Double.NaN))
    show("zeros", value(0.0), value(-0.0))
    show("NaN in a pair", value(Double.NaN to 1), value(Double.NaN to 1))
    show("lists", value(listOf(1, 2)), value(listOf(1, 2)))
    show("null", value<Int?>(null), value<Int?>(null))
    show("null and 0", value<Int?>(null), value<Int?>(0))
    show("null and empty", value<List<Int>?>(null), value<List<Int>?>(listOf()))
    show("objects", value(Id(1)), value(Id(1)))
    show("own equals", value(Mod(1)), value(Mod(11)))
    show("nested", value(closed<Int>()), value(closed<Int>()))
}

fun states() {
    val cause = IllegalStateException("x")
    show("failed", failed<Int>(), failed())
    show("closed", closed<Int>(), closed())
    show("one cause", closed<Int>(cause), closed(cause))
    show("two causes", closed<Int>(cause), closed(IllegalStateException("x")))
    show("equal causes", closed<Int>(Code(1)), closed(Code(1)))
    show("cause and none", closed<Int>(cause), closed())
    show("failed and closed", failed<Int>(), closed())
    show("value and failed", value(0), failed())
    println("${value(5).hashCode()} ${value("ab").hashCode()} ${closed<Int>().hashCode()} ${closed<Int>(Code(7)).hashCode()} ${value<Int?>(null).hashCode()}")
}

fun nullsAndTypes() {
    val none: ChannelResult<Int>? = null
    val some: ChannelResult<Int>? = value(5)
    println("${none == null} ${some == none} ${some == value(5)} ${none in listOf(some, null)} ${sameAny(none, null)} ${some?.equals(5)}")
    val a: Any = value(5)
    println("${a == value<Any>(5)} ${a == value(5L)} ${a == 5} ${a == Result.success(5)} ${(closed<Int>() as Any) == (closed<String>() as Any)}")
    println(when (a) { value(4) -> "four"; value(5) -> "five"; else -> "other" })
}

fun classesAndKeys() {
    println("${Reply("a", value(1)) == Reply("a", value(1))} ${Reply("a", null) == Reply("a", value(1))} ${Reply("a", value(1)).hashCode()} ${Reply("a", null).hashCode()}")
    println("${Box(closed<Int>()) == Box(closed<Int>())} ${Box(value(0.0)) == Box(value(-0.0))} ${Box(value("x")).hashCode()} ${Box(value(3)).copy(result = failed())}")
    val seen = mutableSetOf(value(1), value(1), failed(), failed(), closed())
    println("${seen.size} ${seen.add(closed())} ${seen.remove(value(1))} ${value(1) in seen}")
    val names = mapOf(value(1) to "one", closed<Int>() to "end")
    println("${names[value(1)]} ${names[closed()]} ${names[failed()]} ${mapOf(Box(value(1)) to 2)[Box(value(1))]}")
    println("${listOf(value(1), value(2), value(1)).distinct()} ${listOf(value(1), value(2), value(1)).groupBy { it }.map { (k, v) -> "${k.getOrNull()}x${v.size}" }}")
    println("${listOf(failed(), value(2)).indexOf(value(2))} ${arrayOf(value(1), value(2)).contains(value(2))} ${(value(1) to 2) == (value(1) to 2)}")
}

/** The members of the value run where they stand, also when a later part of the text needs statements. */
fun order() {
    val a = value(Loud(1))
    val b = value(Loud(1))
    println("$log ${if (a == b) { val n = log.size; n * 2 } else 0} $log")
    println("$log ${if (a.hashCode() == 1) { val n = log.size; n * 2 } else 0} $log")
    println("$log $a ${if (b.toString() == "") 0 else { val n = log.size; n * 2 }} $log")
}

fun operations() = runBlocking {
    val ch = Channel<Int>(2)
    println("${ch.trySend(1) == ch.trySend(1)} ${ch.trySend(1) == ch.trySend(1)} ${ch.receiveCatching() == ch.tryReceive()} ${ch.tryReceive() == ch.tryReceive()}")
    ch.close()
    println("${ch.tryReceive() == ch.tryReceive()} ${ch.receiveCatching() == ch.tryReceive()} ${ch.trySend(1) == ch.trySend(1)}")
}

fun main() {
    values()
    states()
    nullsAndTypes()
    classesAndKeys()
    order()
    operations()
}
