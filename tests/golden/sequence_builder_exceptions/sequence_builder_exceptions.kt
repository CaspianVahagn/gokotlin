// P-505: `try` around a `yield`: a `catch` sees the exceptions of the block and of its helpers, never one of the consumer; each sequence is stopped and left by an exception at every element.
fun <T> consume(name: String, s: Sequence<T>, stopAt: Int = 100, throwAt: Int = 100) {
    val seen = mutableListOf<T>()
    try {
        for (x in s) {
            seen.add(x)
            if (seen.size == throwAt) throw IllegalStateException("consumer")
            if (seen.size == stopAt) break
        }
        println("$name $seen done")
    } catch (e: Exception) { println("$name $seen threw ${e.message}") }
}
fun <T> all(name: String, s: Sequence<T>) {
    consume("$name all", s)
    for (i in 1..3) { consume("$name stop$i", s, stopAt = i); consume("$name throw$i", s, throwAt = i) }
    try { println("$name take ${s.take(2).toList()}") } catch (e: Exception) { println("$name take $e") }
    try { println("$name first ${s.firstOrNull()}") } catch (e: Exception) { println("$name first $e") }
    try { println("$name zip ${s.zip(s).toList()}") } catch (e: Exception) { println("$name zip $e") }
    try { println("$name zip1 ${sequenceOf(1).zip(s).toList()}") } catch (e: Exception) { println("$name zip1 $e") }
}
fun parse(s: String): Int = if (s == "x") throw IllegalArgumentException("bad $s") else s.length
inline fun <T> retry(n: Int, f: (Int) -> T): T? { var i = 0; while (true) { try { return f(i) } catch (e: IllegalArgumentException) { println("retry $i"); if (++i >= n) return null } } }

suspend fun SequenceScope<Int>.caught(n: Int) {
    try { yield(n); if (n % 2 == 0) throw IllegalStateException("own $n"); yield(n + 1) } catch (e: IllegalStateException) { println("helper caught ${e.message}"); yield(-n) }
}
suspend fun SequenceScope<Int>.fails(n: Int) { yield(n); throw IllegalStateException("fails $n") }
suspend fun SequenceScope<Int>.valued(n: Int): Int = try { yield(n); parse("x") } catch (e: IllegalArgumentException) { yield(n * 10); n * 100 }

fun main() {
    all("catch", sequence { try { yield(1); yield(2) } catch (e: Exception) { println("WRONG ${e.message}") }; yield(3) })
    all("throwable", sequence { try { yield(1); yield(2) } catch (e: Throwable) { println("WRONG ${e.message}"); yield(9) }; yield(3) })
    all("own", sequence { try { yield(1); parse("x"); yield(2) } catch (e: IllegalArgumentException) { println("own ${e.message}"); yield(7) }; yield(3) })
    all("catch yields", sequence { for (s in listOf("a", "x", "bb")) { val n = try { parse(s) } catch (e: IllegalArgumentException) { yield(-1); 0 }; yield(n) } })
    all("nested", sequence { try { try { yield(1); parse("x") } catch (e: IllegalStateException) { println("WRONG inner") } } catch (e: IllegalArgumentException) { println("outer ${e.message}"); yield(5) } })
    all("rethrow", sequence { try { yield(1); parse("x") } catch (e: IllegalArgumentException) { throw IllegalStateException("wrapped", e) } })
    all("try value", sequence { val v = try { yield(1); "ok" } catch (e: Exception) { "bad" }; println(v); yield(2) })
    all("loop in try", sequence { try { for (i in 1..4) { if (i == 3) continue; yield(i) } } catch (e: Exception) { println("WRONG") } })
    all("try in loop", sequence { for (i in 1..4) { try { if (i == 2) continue; if (i == 4) break; yield(i) } catch (e: Exception) { println("WRONG") } }; yield(100) })
    all("return in try", sequence { try { yield(1); if (parse("a") == 1) return@sequence; yield(2) } catch (e: Exception) { println("WRONG") } })
    all("helper", sequence { caught(1); caught(2) })
    all("helper in try", sequence { try { fails(1) } catch (e: IllegalStateException) { println("block caught ${e.message}"); yield(8) }; yield(9) })
    all("helper in helper", sequence { suspend fun SequenceScope<Int>.two() { caught(4); try { fails(5) } catch (e: Exception) { println("two ${e.message}") } }; two(); yield(6) })
    all("valued", sequence { yield(valued(1)); yield(valued(2)) })
    all("inline catch", sequence { val r = retry(2) { yield(it); parse(if (it == 0) "x" else "abc") }; yield(r ?: -5) })
    all("runCatching", sequence { val r = 5.runCatching { yield(this); parse("x") }; println(r.exceptionOrNull()?.message); yield(6) })
    all("yieldAll in try", sequence { try { yieldAll(listOf(1, 2)); yieldAll(sequenceOf(3)) } catch (e: Exception) { println("WRONG") } })
    all("block throws", sequence { yield(1); yield(2); parse("x") })
    all("throws at once", sequence<Int> { parse("x") })
    all("sequence in sequence", sequence { try { for (x in sequence { yield(1); yield(2); parse("x") }) { yield(x * 10) } } catch (e: IllegalArgumentException) { println("inner source ${e.message}"); yield(0) } })
    val away = "a"; val emit = "e"
    all("names", sequence { try { yield(away); val emit = "f"; yield(emit) } catch (e: Exception) { println("WRONG") }; yield(emit) })
    // a consumer that is a sequence itself, and one that catches in the loop
    val base = sequence { try { yield(1); yield(2); yield(3) } catch (e: Exception) { println("WRONG ${e.message}") } }
    println(base.map { try { if (it == 2) parse("x") else it } catch (e: Exception) { -it } }.toList())
    try { println(base.map { if (it == 2) parse("x") else it }.toList()) } catch (e: Exception) { println("map threw ${e.message}") }
    try { base.forEach { val z = 0; if (it == 2) println(1 / z) } } catch (e: ArithmeticException) { println("arithmetic ${e.message}") }
    fun f(): Int { for (x in base) if (x == 2) return x * 100; return 0 }
    println(f())
}
