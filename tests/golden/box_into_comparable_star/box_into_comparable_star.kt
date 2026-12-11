// P-203: a box (`Double?`, a `*float64`) that goes where Go has `any` holds the value or nil, also when the Kotlin type of that `any` is `Comparable<*>`
// (the supertype Kotlin infers for a mixed literal), not only `Any`
fun describe(v: Any?): String = when (v) {
    null -> "null"
    is Double -> "double $v"
    is Int -> "int $v"
    is String -> "string $v"
    else -> "other $v"
}

class Version(val n: Int) : Comparable<Version> {
    override fun compareTo(other: Version): Int = n - other.n
    override fun toString(): String = "v$n"
}

fun widest(d: Double?): Comparable<*>? = d

fun maker(f: () -> Double?): () -> Comparable<*>? = f

fun pairOf(p: Pair<Int?, String>): Pair<Comparable<*>?, String> = p

fun main() {
    // the acceptance program
    val d: Double? = 1.5
    val mixed = mapOf("n" to d, "s" to "x")
    val v: Any? = mixed["n"]
    println(v is Double)

    // a null box is a nil any
    val none: Double? = if (d == null) 2.0 else null
    val withNull = mapOf("n" to none, "s" to "x")
    println(withNull["n"] == null)
    println(describe(withNull["n"]))

    // a list literal, a mutable map, a variable, a result, a function type, a tuple component
    val n: Int? = 7
    val list = listOf(1, "a", d, n, none)
    for (x in list) println(describe(x))
    val mm = mutableMapOf("n" to n, "s" to "y")
    mm["m"] = d
    println(describe(mm["n"]))
    println(describe(mm["m"]))
    val c: Comparable<*>? = n
    println(describe(c))
    val cAny: Any? = c
    println(cAny is Int)
    println(describe(widest(d)))
    println(describe(widest(null)))
    println(describe(maker { d }()))
    println(describe(maker { null }()))
    val p = pairOf(Pair(n, "q"))
    println(describe(p.first))
    val first: Any? = p.first
    println(first is Int)
    val q = pairOf(Pair(null, "r"))
    println(q.first == null)

    // a nil class pointer that goes into the same any is a nil interface
    val nv: Version? = if (d == null) Version(1) else null
    val versions = mapOf("v" to nv, "s" to "x")
    println(versions["v"] == null)
    println(describe(versions["v"]))
    val sv = mapOf("v" to Version(2), "s" to "x")
    println(describe(sv["v"]))

    // stored through a type parameter whose Go type is any (`set`, `add`, `put`)
    mm["v"] = nv
    println(mm["v"] == null)
    val anyList = mutableListOf<Any?>()
    anyList.add(d)
    anyList.add(nv)
    anyList.add(n)
    println(describe(anyList[0]))
    println(anyList[1] == null)
    println(anyList[2] is Int)
    val anyMap = mutableMapOf<String, Any?>()
    anyMap["d"] = d
    anyMap.put("v", nv)
    println(describe(anyMap["d"]))
    println(anyMap["v"] == null)
    val comparables = mutableListOf<Comparable<*>?>()
    comparables.add(n)
    comparables.add(none)
    println(describe(comparables[0]))
    println(describe(comparables[1]))

    // casts back from the any
    val back: Any? = mixed["n"]
    println((back as Double) + 1.0)
    val fourth: Any? = list[3]
    println((fourth as? Int)?.plus(1))
}
