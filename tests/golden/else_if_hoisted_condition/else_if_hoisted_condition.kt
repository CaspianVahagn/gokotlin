// P-232 (GK-090): a condition of an `else if` (or of a later `when` branch) that needs statements of its own (elvis, safe call,
// `when` expression) gets them in the `else { }` before its `if`; on the right of `&&` / `||` they run only when Kotlin evaluates that side

fun log(s: String): String { println("  eval $s"); return s }

class Box(val name: String)

// the GK-090 shape: an elvis on the right of `&&` in an `else if`
fun gk090(t: String, cfg: Map<String, String>): String {
    if (t == "a") { return "A" } else if (t == "b" && (cfg["k"] ?: "true") != "false") { return "B" }
    return "-"
}

// an elvis with a side effect on the right of `&&` and of `||`
fun andElvis(t: String, v: String?): String {
    if (t == "a") return "A"
    else if (t == "b" && (v ?: log("dflt")) == "dflt") return "B"
    else if (t == "c" || (v ?: log("other")) == "x") return "C-or-x"
    return "-"
}

// a safe call in an `else if`, alone and on the right of `&&`
fun safeCall(t: String, b: Box?): String {
    return if (t == "a") "A"
    else if (b?.name?.let { log(it) } == "box") "named box"
    else if (t == "c" && b?.name?.length == 3) "c with a three-letter box"
    else "-"
}

// a `when` expression in an `else if` condition, on the right of `||`
fun whenCond(n: Int, t: String): String {
    var r = "-"
    if (n == 0) {
        r = "zero"
    } else if (n < 0 || when (t) { "neg" -> log("neg") == "neg"; else -> false }) {
        r = "negative or neg"
    } else if (when { n > 100 -> log("big") ; else -> log("small") } == "big") {
        r = "big"
    }
    return r
}

// a subject-less `when` whose later branches need statements; also as a value
fun whenBranches(n: Int, m: Map<Int, String>): String = when {
    n == 0 -> "zero"
    (m[n] ?: log("none")) == "one" -> "one"
    n > 5 && (m[n]?.length ?: 0) > 3 -> "long"
    else -> "other"
}

fun main() {
    println(gk090("a", mapOf()))
    println(gk090("b", mapOf()))
    println(gk090("b", mapOf("k" to "false")))
    println(gk090("c", mapOf()))

    println(andElvis("a", null))
    println(andElvis("b", null))
    println(andElvis("b", "v"))
    println(andElvis("c", null))
    println(andElvis("d", "x"))
    println(andElvis("d", null))

    println(safeCall("a", Box("box")))
    println(safeCall("b", Box("box")))
    println(safeCall("c", Box("abc")))
    println(safeCall("c", null))

    println(whenCond(0, "neg"))
    println(whenCond(1, "neg"))
    println(whenCond(-1, "neg"))
    println(whenCond(200, "x"))
    println(whenCond(2, "x"))

    val m = mapOf(1 to "one", 7 to "seven", 8 to "ei")
    println(whenBranches(0, m))
    println(whenBranches(1, m))
    println(whenBranches(7, m))
    println(whenBranches(8, m))
    println(whenBranches(2, m))
}
