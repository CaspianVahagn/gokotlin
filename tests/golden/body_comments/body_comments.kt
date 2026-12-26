// P-547: a comment of a function body stands in the Go function, above the statement it belongs to. (not in a body)
import kotlin.math.sqrt

/** The KDoc stays the doc comment. */
fun solve(a: Double, b: Double, c: Double): Double? {
    // The discriminant decides.
    // Negative: no real root.
    val d = b * b - 4 * a * c
    if (d < 0) {
        // nothing to find
        return null
    }

    /*
     * Of the two roots,
     * the larger one.
     */
    val root = (-b + sqrt(d)) / (2 * a) // the usual formula
    return root // done
    // unreachable text at the end of the block: left out
}

fun kind(n: Int): String {
    // the order matters
    return when {
        // small first
        n < 10 -> "small"
        // then the rest
        n < 100 -> {
            // in the branch
            val s = "medium"
            s
        }
        else -> "large" // everything else
    }
}

fun classify(xs: List<Int>): Int {
    var sum = 0
    for (x in xs) {
        // only the even ones
        if (x % 2 == 0) sum += x // add it
        else {
            //TODO a comment without a space
            sum -= 1
        }
    }
    val text = xs
        // inside an expression: left out
        .map { it + 1 }
        .joinToString("") {
            // in a lambda
            it.toString()
        }
    // go:embed is no directive here
    /* one line */ sum += text.length
    // folded away, with its statement
    if (false) sum = 0
    try {
        // may fail
        sum += text.toInt()
    } catch (e: NumberFormatException) {
        // too long
        sum = -1
    } finally {
        // always
        sum *= 2
    }
    return sum
}

inline fun twice(f: () -> Unit) {
    // of the inline function: not at its call sites
    f()
    f()
}

class Counter(start: Int) {
    // a member comment: not in a body
    var n = start
    val half: Int
        get() {
            // the getter
            return n / 2
        }

    init {
        // checks the start
        require(start >= 0) { "negative" }
    }

    fun next(): Int {
        fun step(): Int {
            // of a local function
            return 1
        }
        // moves on
        n += step()
        return n
    }
}

val table = run {
    // of a property
    val m = mutableListOf(1)
    m.add(2)
    m
}

fun raw(): String {
    val s = """
        // no comment
    """.trimIndent()
    // after the raw string
    return s
}

fun main() {
    println(solve(1.0, -3.0, 2.0)) // prints 2.0
    println(solve(1.0, 0.0, 1.0)); println(kind(5)) /* two */ ; println(kind(50))
    println(kind(500)); println(classify(listOf(1, 2, 3, 4)))
    /**/
    // calls twice
    twice { println("x") }
    val c = Counter(3)
    println(c.next()); println(c.half); println(table); println(raw())
}
