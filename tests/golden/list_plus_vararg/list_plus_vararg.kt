// P-466: `list + array` and `list + vararg` append the elements, as in Kotlin; so do the other operators that take an array; kotlin.test.assertContains.
import kotlin.test.assertContains
import kotlin.test.assertContentEquals

fun untyped(vararg args: String) {
    val l = listOf("-a") + args
    println(l)
    println(l.size)
}

fun typed(vararg args: String): List<String> {
    val l: List<String> = listOf("-b") + args
    return l
}

// a primitive vararg is an IntArray, no Array: Kotlin adds it as one element, `toList()` appends the numbers
fun primitive(vararg args: Int) {
    val l = listOf(0) + args.toList()
    println(l)
    println((listOf<Any>(0) + args).size)
}

fun operators(vararg args: String) {
    println(listOf("x", "keep", "y") - args)
    println((setOf("a") + args).sorted())
    println((setOf("x", "keep") - args).sorted())
    val ms = mutableListOf("m")
    ms += args
    println(ms)
    ms -= args
    println(ms)
    val s = mutableSetOf("s")
    s += args
    println(s.size)
    s -= args
    println(s)
    s.addAll(args)
    s.retainAll(args)
    println(s.sorted())
    s.removeAll(args)
    println(s.size)
    println(args.contentEquals(arrayOf("x", "y")))
}

// `-`, `-=` and `removeAll` remove every occurrence; an empty array removes nothing
fun duplicates(vararg args: Int) {
    val ones = arrayOf(1)
    val l = mutableListOf(1, 1, 2)
    l -= ones
    println(l)
    l -= arrayOf<Int>()
    println(l)
    println(listOf(1, 2, 1, 3) - ones)
    println(listOf(1, 2, 1) - arrayOf<Int>())
    val r = mutableListOf(3, 1, 3, 2, 1)
    println(r.removeAll(arrayOf(3)))
    println(r)
    println(r.removeAll(arrayOf(9)))
    println(r.retainAll(ones))
    println(r)
    val p = mutableListOf(5)
    p += arrayOf(5, 5)
    println(p)
    println(listOf(5) + arrayOf(5, 5))
    println((setOf(1, 2, 3) - arrayOf(1, 1)).sorted())
    println((setOf(1) + arrayOf(2, 2)).sorted())
    val s = mutableSetOf(1, 2, 3)
    s -= arrayOf(1, 1)
    println(s.sorted())
}

// Q1142: the `Iterable`, `List` and `Set` forms of `+` / `-`; `bag` is typed `Iterable`, so the element must not win
class Bag(private vararg val items: Int) : Iterable<Int> {
    override fun iterator(): Iterator<Int> = object : Iterator<Int> {
        var i = 0
        override fun hasNext(): Boolean = i < items.size
        override fun next(): Int = items[i++]
    }
}

fun iterables() {
    val bag: Iterable<Int> = listOf(2)
    println(listOf<Any>(1, 2, 2) - bag)
    println(listOf(1, 2, 1, 3) - Bag(1))
    println(listOf(1, 2, 1) - listOf(1))
    println(listOf(1, 2, 1) - setOf(1))
    println(listOf(1, 2, 1) - 1)
    println((setOf(1) + bag).sorted())
    println((setOf(1) + Bag(3, 3)).sorted())
    println((setOf(1) + setOf(4)).sorted())
    println((setOf(1) + listOf(5)).sorted())
    println((setOf(1) + 6).sorted())
    println((setOf(1, 2, 3) - listOf(1, 1)).sorted())
    println((setOf(1, 2, 3) - bag).sorted())
    println((setOf(1, 2, 3) - setOf(3)).sorted())
    println((setOf(1, 2, 3) - 3).sorted())
}

fun asserts(vararg args: String) {
    assertContentEquals(arrayOf("x", "y"), args)
    assertContains(args, "x")
    assertContains(listOf(1, 2), 2)
    assertContains(setOf("a", "b"), "b")
    assertContains(sequenceOf(1, 2, 3), 3)
    assertContains(mapOf("k" to 1), "k")
    assertContains("hello", 'e')
    assertContains("hello", "ell", "substring")
    println("all found")
    try {
        assertContains(listOf(1, 2), 3, "numbers")
    } catch (e: AssertionError) {
        println(e.message)
    }
    try {
        assertContains(args, "z")
    } catch (e: AssertionError) {
        println(e.message)
    }
    try {
        assertContains(mapOf("k" to 1), "q")
    } catch (e: AssertionError) {
        println(e.message)
    }
}

fun main() {
    untyped("x", "y")
    untyped()
    println(typed("x", "y"))
    println(typed())
    primitive(1, 2)
    operators("x", "y")
    duplicates()
    iterables()
    asserts("x", "y")
}
