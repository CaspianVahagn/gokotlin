// P-337 (MK-29): a top-level `val` given to an inline function is read where the body uses it, like a local `val`; one that may change is still copied.

val EmphasisFilter = listOf("class", "id")

var mutableFilter = listOf("style")

val computedFilter: List<String>
    get() = listOf("computed", "fresh")

var reads = 0

inline fun openTag(name: String, filter: List<String>): String =
    if (filter.isEmpty()) "<$name>" else "<" + name + " " + filter.size + ":" + filter[0] + ">"

inline fun withChange(filter: List<String>, change: () -> Unit): String {
    change()
    return filter.joinToString(",")
}

fun tag(): String = openTag("em", EmphasisFilter)

// a `var` and a custom getter keep their copy: the body may run after a change, the getter computes anew
fun tagVar(): String = withChange(mutableFilter) { mutableFilter = listOf("changed") }

fun tagComputed(): String = openTag("b", computedFilter)

// a local of the body named like the package variable (Go names it apart, but this is not checked here): the copy stays
inline fun shadowing(filter: List<String>): Int {
    val EmphasisFilter = 1
    return filter.size + EmphasisFilter
}

fun shadowed(): Int = shadowing(EmphasisFilter)

// a top-level `val` before an operand that needs statements is not spilled
fun pick(c: Boolean): String = describe(EmphasisFilter, if (c) "yes" else { reads++; "no" })

fun describe(xs: List<String>, s: String): String = xs.size.toString() + s

fun main() {
    println(tag())
    println(tagVar())
    println(mutableFilter)
    println(tagComputed())
    println(shadowed())
    println(pick(true))
    println(pick(false))
    println(reads)
}
