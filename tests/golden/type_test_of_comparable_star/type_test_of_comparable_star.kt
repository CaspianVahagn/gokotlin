// P-207: `is` / `as` / `as?` of a value whose Kotlin type is `Comparable<*>` (Go `any`, the value type of a mixed literal) work as on an `Any`:
// since P-203 a box stored there is its value, so the Go type assertion gives Kotlin's answer
fun kind(v: Comparable<*>?): String = when (v) {
    null -> "null"
    is Int -> "int ${v + 1}"
    is String -> "string ${v.length}"
    is Double -> "double $v"
    else -> "other"
}

class Version(val n: Int) : Comparable<Version> {
    override fun compareTo(other: Version): Int = n - other.n
    override fun toString(): String = "v$n"
}

fun main() {
    val mixed = mapOf("n" to 1, "s" to "x")
    // the four forms of the ticket
    println(mixed["n"] is Int)
    println(mixed["n"] as Int)
    println(mixed["s"] as? String)
    when (mixed["n"]) {
        is Int -> println("Int branch")
        is String -> println("String branch")
        else -> println("else branch")
    }
    // the subject bound to a name is smart cast in each branch
    when (val c = mixed["n"]) {
        is String -> println(c.length)
        is Int -> println(c * 10)
        else -> println("else")
    }

    // a missing key: null is no Int, `as?` is null, `as` throws a NullPointerException
    println(mixed["missing"] is Int)
    println(mixed["missing"] !is Int)
    println(mixed["missing"] as? String)
    println(mixed["missing"] as Int?)
    try {
        println(mixed["missing"] as Int)
    } catch (e: NullPointerException) {
        println("NullPointerException")
    }
    // a value of another type: `as` throws a ClassCastException, `as?` is null
    try {
        println(mixed["s"] as Int)
    } catch (e: ClassCastException) {
        println("ClassCastException")
    }
    println(mixed["s"] as? Int)
    println(mixed["n"] !is String)
    println(mixed["n"] is Int?)

    // a box stored into the any (P-203) is tested as its value
    val d: Double? = 2.5
    val boxed = mapOf("d" to d, "s" to "y")
    println(boxed["d"] is Double)
    println((boxed["d"] as Double) * 2)
    println(kind(boxed["d"]))

    // a local of type Comparable<*> narrows like an Any (smart cast)
    val v = mixed["n"]
    if (v is Int) println(v + 41)
    if (v is Int && v > 0) println("positive")
    val s: Comparable<*> = "hello"
    if (s is String) println(s.uppercase())
    println(kind(mixed["s"]))
    println(kind(null))
    println(kind(Version(3)))

    // a class of the user's code as the target
    val versions = mapOf("v" to Version(4), "s" to "z")
    println(versions["v"] is Version)
    println((versions["v"] as Version).n)
    println((versions["s"] as? Version)?.n)

    // an element of a mixed list
    val items = listOf(1, "a", 2.0)
    println(items.filter { it is Int }.size)
    println(items.map { (it as? String) ?: "-" })
    for (x in items) println(kind(x))
}
