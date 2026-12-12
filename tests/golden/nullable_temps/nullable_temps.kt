// P-243: fewer temporaries around nullable values

class Node(val name: String?, val next: Node?)

var calls = 0

fun fetch(n: Node?): Node? {
    calls++
    println("fetch")
    return n
}

// a side-effecting receiver of a safe call is evaluated once
fun nextName(n: Node?): String = fetch(n)?.next?.name ?: "none"

// the left side of an elvis that is a parameter is read in place, no copy
fun orEmpty(s: String?): String = s ?: ""

// a `val` source: no copy either
fun firstChar(s: String?): Char {
    val t = s
    return t?.get(0) ?: '?'
}

// a `var` source that the code after the copy assigns keeps its copy (the old value is read)
fun bump(start: Int?): Int {
    var n = start
    val r = n ?: run { n = 5; -1 }
    return r + (n ?: 0)
}

// a `var` that a lambda assigns: a call between the copy and its reads may change it
fun viaLambda(): String {
    var s: String? = "a"
    val change = { s = "z"; "!" }
    val r = s?.plus(change()) ?: "gone"
    return r + " " + s
}

// `!!` of a `val` that a test proved non-null is the value; elsewhere it keeps its NullPointerException
fun sumPresent(xs: List<Int?>): Int {
    var sum = 0
    for (x in xs) {
        if (x != null) sum += x!!
    }
    return sum
}

fun lengths(a: String?, b: String?): Int = if (a != null && b != null) a!!.length + b!!.length else -1

// a safe call whose value is unused: `if x != nil { ... }`
fun greet(n: Node?) {
    n?.name?.let { println("hi $it") }
}

fun mustName(n: Node): String = n.name!!

// the generated hashCode tests each nullable field and reads it in the else: `*t.Tag`
data class Tagged(val tag: String?, val n: Int?)

// a `val` set in branches, then tested: its `!!` is the value
@Suppress("UNNECESSARY_NOT_NULL_ASSERTION")
fun pick(c: Boolean): Int? {
    val v = if (c) 3 else null
    return if (v != null && v!! > 1) v!! * 2 else null
}

fun main() {
    val chain = Node("a", Node("b", null))
    println(nextName(chain))
    println(nextName(null))
    println(calls)
    println(orEmpty(null) + orEmpty("x"))
    println(firstChar("kt"))
    println(firstChar(null))
    println(bump(3))
    println(bump(null))
    println(viaLambda())
    println(sumPresent(listOf(1, null, 4)))
    println(lengths("ab", "c"))
    println(lengths("ab", null))
    greet(chain)
    greet(Node(null, null))
    greet(null)
    println(mustName(chain))
    println(Tagged("a", 1).hashCode())
    println(Tagged(null, null).hashCode())
    println(Tagged("a", 1) == Tagged("a", 1))
    println(pick(true))
    println(pick(false))
    try {
        mustName(Node(null, null))
    } catch (e: NullPointerException) {
        println("npe")
    }
}
