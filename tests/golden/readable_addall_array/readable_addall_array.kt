// P-337 (MK-35): `list.addAll(array)` of the list's own element type is one Go `append` of the array's elements; an array of a subtype keeps the loop
// that converts each element, and so does a set.

interface Option {
    fun id(): Int
}

class Opt(val n: Int) : Option {
    override fun id() = n
}

class Builder {
    val options = ArrayList<Option>()

    fun with(vararg opts: Option): Builder {
        options.addAll(opts)
        return this
    }
}

fun strings(vararg xs: String): List<String> = buildList {
    add("first")
    addAll(xs)
}

fun ofArray(l: MutableList<String>, arr: Array<String>) {
    l.addAll(arr)
}

// `Array<Opt>` into a `MutableList<Option>`: `[]*Opt` is no `[]Option`, each element is converted
fun subtypes(vararg opts: Opt): List<Int> {
    val l = mutableListOf<Option>()
    l.addAll(opts)
    return l.map { it.id() }
}

fun toSet(vararg xs: String): Set<String> {
    val s = HashSet<String>()
    s.addAll(xs)
    return s
}

fun main() {
    println(Builder().with(Opt(1), Opt(2)).with().options.map { it.id() })
    println(strings("a", "b"))
    println(strings())
    val l = mutableListOf("x")
    ofArray(l, arrayOf("y", "z"))
    println(l)
    println(subtypes(Opt(4), Opt(5)))
    println(toSet("q", "q", "r").size)
}
