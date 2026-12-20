// P-416 (Q1020, Q1021): the text of a value agrees with its equality (P-346, P-405). A nil slice or map inside a value of a type parameter is null, so
// `"$t"` of a `T` holding a null `List<Int>?` prints `null` (was `[]`); a nil element of a non-null `List<List<String>>` that Go made is the empty list, so
// it prints `[]` (was `null`). Text paths: templates, `toString()`, `"" + x`, `println`, `joinToString`, the generated `toString` of a data class. The goldens
// whose static types make nothing new null keep `rt.ToString` / `rt.ToStringNull`; `rt.ToStringNulls` only where a non-null collection is nested.
import go.encoding.json.unmarshal
import gokotlin.GoTags

fun <T> show(t: T) = "$t"

fun <T : Any> showCall(t: T) = t.toString()

fun <T> showPlus(t: T) = "" + t

fun <T> showOpt(t: T?) = "<$t>"

fun <T> printIt(t: T) = println(t)

fun <T> showList(xs: List<T>) = "$xs"

fun <T> showNested(xs: List<List<T>>) = "$xs"

fun <T> joined(xs: List<T>) = xs.joinToString("|")

// a type parameter that cannot be a collection keeps rt.ToString
fun <T : Comparable<T>> showOrdered(t: T) = "$t"

data class Box<T>(val v: T)

data class Pairs<A, B>(val a: A, val b: List<B>)

@GoTags("json")
class Doc(
    var rows: List<List<String>> = emptyList(),
    var opt: List<List<String>?> = emptyList(),
    var groups: Map<String, List<String>> = emptyMap(),
    var deep: List<List<List<String>>> = emptyList(),
)

fun main() {
    // the P-405 cases, printed
    println(show<List<Int>?>(null))
    println(show<List<Int>?>(emptyList()))
    println(show<List<Int>?>(listOf(1)))
    println(show<Map<String, Int>?>(null))
    println(show<IntArray?>(null))
    println(show<Any?>(null))
    println(show<String?>(null))
    println(show(1))
    println(showCall<List<Int>>(emptyList()))
    println(showCall(listOf<List<Int>?>(null)))
    println(showPlus<List<Int>?>(null))
    println(showPlus<List<Int>?>(emptyList()))
    println(showOpt<List<Int>>(null))
    println(showOpt<List<Int>>(emptyList()))
    printIt<List<Int>?>(null)
    printIt<List<Int>?>(emptyList())
    val l = listOf<List<Int>?>(null, emptyList(), listOf(1))
    println(show(l))
    println(showList(l))
    println(showNested<List<Int>?>(listOf(listOf(null, emptyList()))))
    println(joined(l))
    println(joined(listOf<Map<String, Int>?>(null, emptyMap())))
    println(showOrdered("a"))
    val xs: List<Int>? = null
    println(show(xs))

    // a data class of a type parameter: its generated toString
    println(Box<List<Int>?>(null))
    println(Box<List<Int>?>(emptyList()))
    println(Box<List<Int>?>(null).toString())
    println("${Box<Map<String, Int>?>(null)}")
    println(Box(l))
    println(Pairs<List<Int>?, List<Int>?>(null, listOf(null, emptyList())))
    println(Box<Box<List<Int>?>>(Box(null)))

    // a nil element of a non-null collection that Go made is the empty list (Q1021); a nullable element type keeps `null`
    val d = Doc()
    unmarshal(
        """{"rows": [null, ["x"]], "opt": [null, ["y"]], "groups": {"a": null, "b": ["z"]}, "deep": [[null], null]}""".toByteArray(),
        d,
    )
    println(d.rows)
    println("${d.rows}")
    println(d.rows.toString())
    println(d.rows.joinToString("|"))
    println(d.rows == listOf(emptyList(), listOf("x")))
    println(d.opt)
    println(d.groups)
    println("groups ${d.groups}")
    println(d.deep)
    val rows: List<List<String>>? = d.rows
    println(rows)
    // not here: such a value inside a `T` (`Box(d.rows)`) or an `Any` has no static type left, its nil elements print `null` (docs/dialect.md)
}
