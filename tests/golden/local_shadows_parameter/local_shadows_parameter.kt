// P-328 (MK-05): a local that shadows a parameter in the function's outermost Go block is never `n := n` ("no new variables on left side of :=").
// It is the parameter's own variable when nothing reads the parameter after it; otherwise it gets a name of its own (`n_1`).

// the copy is the parameter itself: no statement
fun countdown(n: Int): Int {
    var n = n
    var steps = 0
    while (n > 0) {
        n--
        steps++
    }
    return steps
}

// a new value for the parameter's variable: `n = n * 2`
fun doubled(n: Int): Int {
    println("in $n")
    val n = n * 2
    return n + 1
}

// a lambda's parameter is in the scope of its body's block too
val bump = { n: Int -> var n = n; n += 2; n }

class Reader(private var pos: Int) {
    var log = ""

    // the shape of goktmark's `advance(n)`, a member
    fun advance(n: Int) {
        var n = n
        while (n > 0) {
            pos++
            n--
        }
        log += "at $pos;"
    }
}

class Scaled(n: Int) {
    val v: Int
    val w: Int

    // an init block runs in the constructor's body, next to its parameter
    init {
        var n = n
        n *= 3
        v = n
    }

    // two init blocks with a local of one name are one Go block
    init {
        val k = 1
        w = v + k
    }

    init {
        val k = 2
        println("k $k")
    }
}

// another Go type (`*string` and `string`): a variable of its own
fun length(s: String?): Int {
    val s = s ?: return -1
    return s.length
}

// a lambda made before the local keeps reading the parameter: a variable of its own
fun captured(n: Int): Int {
    val g = { n }
    var n = n
    n += 10
    return g() * 100 + n
}

// `ptr` of the parameter: the pointer keeps the parameter, a variable of its own
fun pointed(n: Int): Int {
    val p = ptr(n)
    var n = n
    n += 5
    return deref(p) * 100 + n
}

// a local of a nested block keeps its name: Go allows it to shadow
fun nested(n: Int): Int {
    if (n > 0) {
        val n = n + 1
        return n
    }
    return n
}

fun loop(xs: List<Int>): Int {
    var sum = 0
    for (x in xs) {
        val x = x * 2
        sum += x
    }
    return sum
}

// the catch parameter and the catch block are one Go block
fun caught(): String {
    try {
        error("boom")
    } catch (e: IllegalStateException) {
        val e = e.message ?: ""
        return e
    }
}

fun main(args: Array<String>) {
    val args = args.size
    println(countdown(3))
    println(doubled(4))
    println(bump(1))
    val r = Reader(0)
    r.advance(2)
    r.advance(3)
    println(r.log)
    val s = Scaled(2)
    println("${s.v} ${s.w}")
    println(length("abc"))
    println(length(null))
    println(captured(1))
    println(pointed(2))
    println(nested(1))
    println(nested(0))
    println(loop(listOf(1, 2)))
    println(caught())
    println(args)
}
