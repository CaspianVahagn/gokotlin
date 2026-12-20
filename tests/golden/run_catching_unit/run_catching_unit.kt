// P-414 (Q1022): runCatching of a Unit block is a Result<Unit> (`rt.Result[struct{}]`, D9): the block is a statement, the value Unit.

fun check(a: Int, b: Int) {
    if (a != b) throw IllegalStateException("expected $a, got $b")
}

var calls = 0

fun count() {
    calls++
}

fun main() {
    val ok = runCatching { check(1, 1) }
    println(ok.isSuccess)
    println(ok)
    val bad = runCatching { check(1, 2) }
    println(bad.isFailure)
    println(bad.exceptionOrNull()?.message)
    bad.onFailure { println("failed: ${it.message}") }
    ok.onSuccess { println("ok: $it") }
    ok.getOrThrow()
    try {
        bad.getOrThrow()
    } catch (e: IllegalStateException) {
        println("rethrown: ${e.message}")
    }
    // a block whose last statement is a Unit call after others
    val r = runCatching {
        count()
        count()
    }
    println("$calls ${r.isSuccess}")
    // receiver form, and a mapCatching to Unit
    val m = 5.runCatching { check(this, 5) }.mapCatching { check(2, 3) }
    println(m.exceptionOrNull()?.message)
    // a Unit value as the argument of a call
    println(count())
    println(calls)
}
