// P-405 (Q822): the equality of generic code reads a nil slice or map inside a value of a type parameter as null, as `x == null` of a `T` does: a null
// list is not equal to an empty one (every collection a program creates is non-nil). Triage repro first.
import kotlin.test.assertEquals

fun <T> same(a: T, b: T) = a == b

fun <T> isNull(a: T) = a == null

fun <T> sameAny(a: T, b: Any?) = a == b

fun <T> sameOpt(a: T?, b: T?) = a == b

fun <T> sameList(a: List<T>, b: List<T>) = a == b

fun <K, V> sameMap(a: Map<K, V>, b: Map<K, V>) = a == b

fun <T> has(xs: List<T>, x: T) = x in xs

fun <T> find(xs: List<T>, x: T) = xs.indexOf(x)

fun <T> hasNested(xs: List<List<T>>, x: List<T>) = x in xs

fun <T> sameArrays(a: Array<T>, b: Array<T>) = a.contentEquals(b)

fun <T : Any> hash(x: T) = x.hashCode()

fun <T> hashOrNull(x: T) = x?.hashCode()

// a type parameter that cannot be a collection keeps rt.Equals
fun <T : Comparable<T>> sameOrdered(a: T, b: T) = a == b

class Box<T>(val v: T) {
    fun holds(o: T) = v == o
}

data class DBox<T>(val v: T)

fun main() {
    println(same<List<Int>?>(null, emptyList()))
    println(same<Any?>(null, emptyList<Int>()))
    val l = listOf<List<Int>?>(null)
    println(l == listOf(emptyList<Int>()))

    println(same<List<Int>?>(emptyList(), null))
    println(same<List<Int>?>(null, null))
    println(same<List<Int>>(emptyList(), emptyList()))
    println(same<List<Int>?>(listOf(1), listOf(1)))
    println(same<Map<String, Int>?>(null, emptyMap()))
    println(same<IntArray?>(null, IntArray(0)))
    println(isNull<List<Int>?>(null))
    println(isNull<List<Int>>(emptyList()))
    println(sameAny<List<Int>?>(null, emptyList<Int>()))
    println(sameOpt<List<Int>>(null, emptyList()))
    val xs: List<Int>? = null
    println(same(xs, emptyList()))
    println(Box<List<Int>?>(null).holds(emptyList()))
    println(Box<Map<String, Int>?>(null).holds(emptyMap()))
    // a null element of the instantiation
    println(same(l, listOf(emptyList<Int>())))
    println(same(l, listOf<List<Int>?>(null)))
    println(sameList(l, listOf(emptyList())))
    println(sameList(listOf<List<Int>?>(listOf(1)), listOf(listOf(1))))
    println(sameMap(mapOf<String, List<Int>?>("a" to null), mapOf<String, List<Int>?>("a" to emptyList<Int>())))
    println(has(l, emptyList()))
    println(has(l, null))
    println(find(listOf<List<Int>?>(listOf(1), null), null))
    println(hasNested<List<Int>?>(listOf(listOf<List<Int>?>(null)), listOf(emptyList())))
    println(hasNested<List<Int>?>(listOf(listOf<List<Int>?>(null)), listOf<List<Int>?>(null)))
    println(sameArrays<List<Int>?>(arrayOf(null), arrayOf(emptyList())))
    println(hash(l))
    println(hashOrNull<List<Int>?>(null))
    println(DBox<List<Int>?>(null) == DBox<List<Int>?>(emptyList()))
    println(DBox<List<Int>?>(null).hashCode() == DBox<List<Int>?>(emptyList()).hashCode())
    println(sameOrdered("a", "a"))
    try {
        assertEquals<List<List<Int>?>>(listOf<List<Int>?>(null), listOf(emptyList()))
        println("assertEquals passed")
    } catch (e: AssertionError) {
        println("assertEquals failed")
    }
    // the empty collections the program makes are not null
    val e = listOf(1, 2)
    println(sameList(listOf(e.filter { it > 5 }), listOf(emptyList())))
    println(sameList(listOf(e.partition { it > 5 }.first), listOf(emptyList())))
    println(sameList(listOf(e.take(0)), listOf(emptyList())))
    println(sameList(e.chunked(1).map { it.filter { x -> x > 5 } }, listOf(emptyList(), emptyList())))
    println(sameList(listOf(e.groupBy { it }.filterKeys { false }), listOf(emptyMap<Int, List<Int>>())))
    println(sameList(listOf(mutableListOf<Int>()), listOf(emptyList())))
}
