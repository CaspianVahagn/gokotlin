// P-848: a `return`, `break` or `continue` in `finally` replaces the one that the `try` or a `catch` has taken, for each pair of them

var seen = ""
fun see(s: String): String { seen += "$s "; return s }

fun ticketList(xs: List<Int>): String { for (x in xs) { try { return "ret" } finally { if (x > 0) continue } }; return "end" }
fun ticketSequence(xs: Sequence<Int>): String { for (x in xs) { try { return "ret" } finally { if (x > 0) continue } }; return "end" }
fun ticketBreak(xs: Sequence<Int>): String { for (x in xs) { try { return "ret" } finally { if (x > 0) break } }; return "end" }

fun returnThenReturn(xs: List<Int>): String {
    for (x in xs) {
        try { see("t$x"); return "ret$x" } finally { if (x < 3) return "fin$x" }
    }
    return "end"
}
fun returnThenReturnInCatch(xs: List<Int>): String {
    for (x in xs) {
        try { if (x > 0) error("e$x"); see("no") } catch (e: IllegalStateException) { see("c$x"); return "ret$x" } finally { see("f$x"); if (x < 3) return "fin$x" }
        see("after$x")
    }
    return "end"
}
fun returnThenBreak(xs: List<Int>): String {
    for (x in xs) {
        try { see("t$x"); return "ret$x" } finally { if (x < 3) break }
    }
    return "end"
}
fun returnThenBreakInCatch(xs: List<Int>): String {
    for (x in xs) {
        try { if (x > 0) error("e$x"); see("no") } catch (e: IllegalStateException) { see("c$x"); return "ret$x" } finally { see("f$x"); if (x < 3) break }
        see("after$x")
    }
    return "end"
}
fun returnThenContinue(xs: List<Int>): String {
    for (x in xs) {
        try { see("t$x"); return "ret$x" } finally { if (x < 3) continue }
    }
    return "end"
}
fun returnThenContinueInCatch(xs: List<Int>): String {
    for (x in xs) {
        try { if (x > 0) error("e$x"); see("no") } catch (e: IllegalStateException) { see("c$x"); return "ret$x" } finally { see("f$x"); if (x < 3) continue }
        see("after$x")
    }
    return "end"
}
fun breakThenReturn(xs: List<Int>): String {
    for (x in xs) {
        try { see("t$x"); break } finally { if (x < 3) return "fin$x" }
    }
    return "end"
}
fun breakThenReturnInCatch(xs: List<Int>): String {
    for (x in xs) {
        try { if (x > 0) error("e$x"); see("no") } catch (e: IllegalStateException) { see("c$x"); break } finally { see("f$x"); if (x < 3) return "fin$x" }
        see("after$x")
    }
    return "end"
}
fun breakThenBreak(xs: List<Int>): String {
    for (x in xs) {
        try { see("t$x"); break } finally { if (x < 3) break }
    }
    return "end"
}
fun breakThenBreakInCatch(xs: List<Int>): String {
    for (x in xs) {
        try { if (x > 0) error("e$x"); see("no") } catch (e: IllegalStateException) { see("c$x"); break } finally { see("f$x"); if (x < 3) break }
        see("after$x")
    }
    return "end"
}
fun breakThenContinue(xs: List<Int>): String {
    for (x in xs) {
        try { see("t$x"); break } finally { if (x < 3) continue }
    }
    return "end"
}
fun breakThenContinueInCatch(xs: List<Int>): String {
    for (x in xs) {
        try { if (x > 0) error("e$x"); see("no") } catch (e: IllegalStateException) { see("c$x"); break } finally { see("f$x"); if (x < 3) continue }
        see("after$x")
    }
    return "end"
}
fun continueThenReturn(xs: List<Int>): String {
    for (x in xs) {
        try { see("t$x"); continue } finally { if (x < 3) return "fin$x" }
    }
    return "end"
}
fun continueThenReturnInCatch(xs: List<Int>): String {
    for (x in xs) {
        try { if (x > 0) error("e$x"); see("no") } catch (e: IllegalStateException) { see("c$x"); continue } finally { see("f$x"); if (x < 3) return "fin$x" }
        see("after$x")
    }
    return "end"
}
fun continueThenBreak(xs: List<Int>): String {
    for (x in xs) {
        try { see("t$x"); continue } finally { if (x < 3) break }
    }
    return "end"
}
fun continueThenBreakInCatch(xs: List<Int>): String {
    for (x in xs) {
        try { if (x > 0) error("e$x"); see("no") } catch (e: IllegalStateException) { see("c$x"); continue } finally { see("f$x"); if (x < 3) break }
        see("after$x")
    }
    return "end"
}
fun continueThenContinue(xs: List<Int>): String {
    for (x in xs) {
        try { see("t$x"); continue } finally { if (x < 3) continue }
    }
    return "end"
}
fun continueThenContinueInCatch(xs: List<Int>): String {
    for (x in xs) {
        try { if (x > 0) error("e$x"); see("no") } catch (e: IllegalStateException) { see("c$x"); continue } finally { see("f$x"); if (x < 3) continue }
        see("after$x")
    }
    return "end"
}

// several jumps in each part, the last way out in both
fun several(xs: List<Int>): String {
    for (x in xs) {
        try { if (x == 1) return "one" else if (x == 2) break else continue } finally { see("f$x"); if (x == 1) continue; if (x == 2) return "two" }
    }
    return "end"
}

fun labels(xs: List<Int>): String {
    outer@ for (y in xs) {
        for (x in xs) {
            try { if (y == 1) break@outer; return "$y$x" } finally { see("$y$x"); if (y == 1) continue@outer; if (x < 3) continue }
        }
    }
    return "end"
}

fun nested(xs: List<Int>): String {
    for (x in xs) {
        try {
            try { return "a$x" } finally { see("i$x"); if (x == 1) continue }
        } finally {
            see("o$x")
            try { if (x == 2) continue } finally { see("p$x") }
        }
    }
    return "end"
}

class Res(val n: Int) : AutoCloseable { override fun close() { see("close$n") } }

fun insideUse(xs: List<Int>): String {
    for (x in xs) { Res(x).use { try { return "u$x" } finally { if (x < 3) continue } } }
    return "end"
}

fun aroundUse(xs: List<Int>): String {
    for (x in xs) { try { Res(x).use { return "u${it.n}" } } finally { if (x < 3) continue } }
    return "end"
}

inline fun <T> guarded(f: () -> T): T { see("lock"); try { return f() } finally { see("unlock") } }

fun insideGuard(xs: List<Int>): String {
    for (x in xs) { guarded { try { return "g$x" } finally { if (x == 1) continue } } }
    return "end"
}

fun ofLambda(c: Boolean): String {
    val s = run { try { return "ret" } finally { if (c) return@run "run" } }
    return "<$s>"
}

fun value(xs: List<Int>): String {
    var s = ""
    for (x in xs) { val v = try { if (x == 1) return "one"; "v$x" } finally { if (x < 3) continue }; s += v }
    return s
}

fun nullable(xs: List<Int>): Int? { for (x in xs) { try { return x } finally { if (x == 1) continue; if (x == 2) return null } }; return 9 }

fun nothingReturned(xs: List<Int>) { for (x in xs) { try { return } finally { if (x < 3) continue } }; see("end") }

// the value of the cancelled `return` is computed
fun computed(): Int { var k = 0; while (true) { try { k += 10; return k++ } finally { if (k > 5) break } }; return k }

// a `finally` that always jumps or throws ends the function
fun alwaysReturns(): Int { try { see("body") } finally { return 7 } }
fun alwaysJumps(xs: List<Int>): String { while (true) { try { see("w") } finally { if (xs.size > 1) return "more" else break } }; return "one" }
fun alwaysThrows(): Int { try { see("body") } finally { throw IllegalStateException("fin") } }

fun show(name: String, f: () -> Any?) {
    seen = ""
    val r = try { f().toString() } catch (e: Exception) { "E " + e.message }
    println("$name: $r $seen")
}

fun main() {
    val xs = listOf(1, 2, 3)
    show("ticketList") { ticketList(xs) }
    show("ticketSequence") { ticketSequence(xs.asSequence()) }
    show("ticketBreak") { ticketBreak(xs.asSequence()) }
    show("returnThenReturn") { returnThenReturn(xs) }
    show("returnThenReturnInCatch") { returnThenReturnInCatch(xs) }
    show("returnThenBreak") { returnThenBreak(xs) }
    show("returnThenBreakInCatch") { returnThenBreakInCatch(xs) }
    show("returnThenContinue") { returnThenContinue(xs) }
    show("returnThenContinueInCatch") { returnThenContinueInCatch(xs) }
    show("breakThenReturn") { breakThenReturn(xs) }
    show("breakThenReturnInCatch") { breakThenReturnInCatch(xs) }
    show("breakThenBreak") { breakThenBreak(xs) }
    show("breakThenBreakInCatch") { breakThenBreakInCatch(xs) }
    show("breakThenContinue") { breakThenContinue(xs) }
    show("breakThenContinueInCatch") { breakThenContinueInCatch(xs) }
    show("continueThenReturn") { continueThenReturn(xs) }
    show("continueThenReturnInCatch") { continueThenReturnInCatch(xs) }
    show("continueThenBreak") { continueThenBreak(xs) }
    show("continueThenBreakInCatch") { continueThenBreakInCatch(xs) }
    show("continueThenContinue") { continueThenContinue(xs) }
    show("continueThenContinueInCatch") { continueThenContinueInCatch(xs) }
    show("several") { several(xs) }
    show("labels") { labels(xs) }
    show("nested") { nested(xs) }
    show("insideUse") { insideUse(xs) }
    show("aroundUse") { aroundUse(xs) }
    show("insideGuard") { insideGuard(xs) }
    show("value") { value(xs) }
    show("nullable") { nullable(xs) }
    show("alwaysJumps") { alwaysJumps(xs) }
    show("several, last") { several(listOf(3)) }
    show("ofLambda") { ofLambda(true) + ofLambda(false) }
    show("nullable, none") { nullable(listOf(1)) }
    show("nothingReturned") { nothingReturned(listOf(1, 2)); "unit" }
    show("computed") { computed() }
    show("alwaysReturns") { alwaysReturns() }
    show("alwaysJumps, one") { alwaysJumps(listOf(1)) }
    show("alwaysThrows") { alwaysThrows() }
}
