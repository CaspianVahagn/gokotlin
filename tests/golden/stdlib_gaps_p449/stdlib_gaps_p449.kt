// P-449: stdlib gaps of the broker demos
import go.os.exec.command
import go.time.Duration
import gokotlin.concurrent.AtomicBoolean
import gokotlin.concurrent.AtomicLong
import gokotlin.concurrent.days
import gokotlin.concurrent.hours
import kotlin.test.assertContentEquals
import kotlin.test.assertIs

class Member(val id: Int)

interface Packet
class Publish(val topic: String) : Packet
class Connect : Packet {
    override fun toString() = "Connect"
}

class Numbers : Iterable<Int> {
    override fun iterator(): Iterator<Int> = Down(3)
}

class Down(private var n: Int) : Iterator<Int> {
    override fun hasNext(): Boolean = n > 0
    override fun next(): Int = n--
}

fun maybe(flag: Boolean): String? = if (flag) "s" else null
fun maybeList(flag: Boolean): List<Int>? = if (flag) listOf(1) else null
fun maybeMutable(flag: Boolean): MutableList<Int>? = if (flag) mutableListOf(2) else null
fun maybeSet(flag: Boolean): Set<Int>? = if (flag) setOf(1) else null
fun maybeMap(flag: Boolean): Map<String, Int>? = if (flag) mapOf("a" to 1) else null
fun bytes(flag: Boolean): ByteArray? = if (flag) byteArrayOf(1, 2) else null

fun failure(block: () -> Unit) {
    try {
        block()
        println("passed")
    } catch (e: AssertionError) {
        println(e.message)
    }
}

fun days() {
    val week: Duration = 7.days
    println("${week == 168.hours} ${2L.days == 48.hours} ${0.days == 0.hours}")
}

fun atomics() {
    val n = AtomicLong(5)
    n.add(2)
    val flag = AtomicBoolean(true)
    println("${n.load()} ${flag.load()} ${AtomicLong().load()} ${AtomicBoolean().load()}")
}

fun empties() {
    println("[${maybe(true).orEmpty()}] [${maybe(false).orEmpty()}]")
    println("${maybeList(true).orEmpty()} ${maybeList(false).orEmpty()} ${maybeMutable(true).orEmpty()} ${maybeMutable(false).orEmpty()}")
    println("${maybeSet(true).orEmpty().size} ${maybeSet(false).orEmpty().size} ${maybeMap(true).orEmpty()} ${maybeMap(false).orEmpty()}")
    val values: Collection<Int>? = maybeMap(false)?.values
    println("${values.orEmpty().size}")
}

fun none() {
    println("${"a.b".none { it == ' ' }} ${"a b".none { it == ' ' }} ${"".none { it == 'a' }} ${"".none()} ${"x".none()}")
}

fun removals() {
    val members = mutableListOf(Member(1), Member(2), Member(1), Member(3))
    val seen = mutableListOf<Int>()
    val removed = members.removeAll {
        seen.add(it.id)
        it.id == 1
    }
    println("$removed ${members.map { it.id }} $seen")
    println("${members.removeAll { it.id > 9 }} ${members.size}")
    println("${members.retainAll { it.id == 3 }} ${members.map { it.id }}")
    println("${members.retainAll { it.id == 3 }} ${members.size}")
    members.removeAll { it.id == 3 }
    println("${members.size} ${members.removeAll { true }}")
    val even: (Int) -> Boolean = { it % 2 == 0 }
    val xs = mutableListOf(1, 2, 3, 4)
    xs.removeAll(even)
    println(xs)
    val cmd = command("echo", "a", "b", "a")
    println("${cmd.args.removeAll { it == "a" }} ${cmd.args}")
}

fun sets() {
    val protocols = mutableSetOf(1, 2)
    val frozen: Set<Int> = protocols.toSet()
    protocols.add(3)
    println("${frozen.size} ${protocols.size} ${3 in frozen}")
    val map = mapOf("a" to 1, "b" to 1)
    println("${map.keys.toSet().size} ${map.values.toSet()} ${listOf(1, 1).toSet()} ${arrayOf(2, 2).toSet()}")
    val iterable: Iterable<Int> = Numbers()
    println("${iterable.toSet().size} ${Numbers().toSet().size} ${(1..3).toSet().size}")
}

fun asserts() {
    val packet: Packet = Publish("t")
    assertIs<Publish>(packet)
    println(packet.topic)
    val other: Packet = Publish("u")
    val typed = assertIs<Publish>(other, "publish")
    println(typed.topic)
    failure { assertIs<Publish>(Connect()) }
    failure { assertIs<Publish>(Connect(), "first packet") }
    failure { assertContentEquals(byteArrayOf(1, 2), bytes(true)) }
    failure { assertContentEquals(bytes(false), bytes(false)) }
    failure { assertContentEquals(bytes(false), bytes(true)) }
    failure { assertContentEquals(bytes(true), bytes(false), "data") }
    failure { assertContentEquals(maybeList(true), maybeList(true)) }
    failure { assertContentEquals(maybeList(true), maybeList(false)) }
    val names: Array<String>? = null
    failure { assertContentEquals(arrayOf("a"), names) }
    val ints: IntArray? = null
    failure { assertContentEquals(ints, intArrayOf(1)) }
    failure { assertContentEquals(intArrayOf(1, 2), intArrayOf(1)) }
    failure { assertContentEquals(intArrayOf(1, 2), intArrayOf(1, 3), "ints") }
    failure { assertContentEquals(longArrayOf(1L), longArrayOf(2L)) }
    failure { assertContentEquals(doubleArrayOf(Double.NaN, 1.0), doubleArrayOf(Double.NaN, 2.0)) }
    failure { assertContentEquals(charArrayOf('a'), charArrayOf('b')) }
    failure { assertContentEquals(booleanArrayOf(true), booleanArrayOf(false)) }
    failure { assertContentEquals(arrayOf("a", "b"), arrayOf("a", "c")) }
    failure { assertContentEquals(bytes(true), byteArrayOf(1)) }
    failure { assertContentEquals(listOf(1, 2), listOf(1, 3)) }
    failure { assertContentEquals(listOf(1, 2), listOf(1), "list") }
    failure { assertContentEquals(listOf(1), maybeList(true).orEmpty() + 2) }
    failure { assertContentEquals(maybeList(true), listOf(2)) }
}

fun main() {
    days()
    atomics()
    empties()
    none()
    removals()
    sets()
    asserts()
    conditions()
}

fun conditions() {
    val xs = mutableListOf(1, 2, 3, 4)
    if (xs.removeAll { it == 1 }) println("removed $xs")
    if (!xs.removeAll { it == 1 }) println("nothing to remove $xs")
    val kept = !xs.retainAll { it > 2 }
    println("$kept $xs")
    if (xs.size > 0) xs.retainAll { it > 3 }
    xs.also { it.removeAll { x -> x > 0 } }
    println(xs)
}
