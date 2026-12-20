// P-414 (Q808): after `r = l` Kotlin knows `l` is null where `r == null`, so it types `if (r == null) l else 3` as `Int?`: a branch value
// (`l`, a `List<Int>?`) has another Go type than the `when`. The value goes where a common Go type (`any`) holds it.

var top: Any? = 0

fun g(y: Int?): String = "g($y)"

// a `return` of the `when`
fun h(l: List<Int>?): Int? {
    var r: Any? = 0
    r = l
    return if (r == null) l else 3
}

fun main() {
    val l: List<Int>? = listOf(1, 2)
    var r: Any? = 1
    r = l
    // the variable takes the branches' values
    val w: Any? = if (r == null) l else 3
    println(w)
    // a temporary for an argument
    println(if (r == null) l else 4)
    // the `when`'s own type: the branch is cast (it is null there)
    val y: Int? = if (r == null) l else 5
    println(g(y))
    // an assignment to a property
    top = if (r == null) l else 6
    println(top)

    // the `l` branch taken: `l` is null there
    val n: List<Int>? = null
    r = n
    val v: Any? = if (r == null) n else 3
    println(v)
    println(if (r == null) n else 4)
    val x: Int? = if (r == null) n else 5
    println(g(x))
    println(h(null))
    println(h(listOf(1)))
}
