import go.testing.allocsPerRun

// P-817: each tail call here gives the next round a new value that never leaves the function. `..R` is the same function without `tailrec`, which has it on the stack:
// the program counts the allocations of both, so each warning is right as long as every line says true. tailrec_allocates_way_out does what the warnings say.
class Range(val low: Int, val high: Int) {
    val mid: Int get() = (low + high) / 2
    fun size() = high - low
}
data class Span(val from: Int, val to: Int)
class Box<T>(val v: T)
class Counter(var c: Int)
class Empty { fun x() = 1 }
open class Scale { open fun of(n: Int, by: Pair<Int, Int>): Int = n }

tailrec fun find(xs: List<Int>, wanted: Int, r: Range): Int {
    if (r.low > r.high) return -1
    val mid = (r.low + r.high) / 2
    if (xs[mid] == wanted) return mid
    return find(xs, wanted, if (xs[mid] < wanted) Range(mid + 1, r.high) else Range(r.low, mid - 1))
}
fun findR(xs: List<Int>, wanted: Int, r: Range): Int {
    if (r.low > r.high) return -1
    val mid = (r.low + r.high) / 2
    if (xs[mid] == wanted) return mid
    return findR(xs, wanted, if (xs[mid] < wanted) Range(mid + 1, r.high) else Range(r.low, mid - 1))
}
tailrec fun sum(n: Int, then: (Int) -> Int): Int = if (n == 0) then(0) else sum(n - 1) { then(it + n) }
fun sumR(n: Int, then: (Int) -> Int): Int = if (n == 0) then(0) else sumR(n - 1) { then(it + n) }
tailrec fun last(n: Int, next: () -> Int): Int = if (n == 0) next() else last(n - 1) { n }
fun lastR(n: Int, next: () -> Int): Int = if (n == 0) next() else lastR(n - 1) { n }
// `best` is read, the result is no box
tailrec fun largest(n: Int, best: Int?): Int = if (n == 0) best ?: 0 else largest(n - 1, if (best == null || n > best) n else best)
fun largestR(n: Int, best: Int?): Int = if (n == 0) best ?: 0 else largestR(n - 1, if (best == null || n > best) n else best)
tailrec fun text(n: Int, s: String?): Int = if (n == 0) s?.length ?: 0 else text(n - 1, "abc")
fun textR(n: Int, s: String?): Int = if (n == 0) s?.length ?: 0 else textR(n - 1, "abc")

// `copy`, `to` and a destructuring, a local name, a receiver
tailrec fun copied(n: Int, s: Span): Int = if (n == 0) s.from else copied(n - 1, s.copy(from = s.to, to = n))
fun copiedR(n: Int, s: Span): Int = if (n == 0) s.from else copiedR(n - 1, s.copy(from = s.to, to = n))
tailrec fun fib(n: Int, p: Pair<Int, Int>): Int { val (a, b) = p; return if (n == 0) a else fib(n - 1, b to a + b) }
fun fibR(n: Int, p: Pair<Int, Int>): Int { val (a, b) = p; return if (n == 0) a else fibR(n - 1, b to a + b) }
tailrec fun named(n: Int, r: Range): Int { if (n == 0) return r.low; val next = Range(r.high, n); return named(n - 1, next) }
fun namedR(n: Int, r: Range): Int { if (n == 0) return r.low; val next = Range(r.high, n); return namedR(n - 1, next) }
tailrec fun Range.shrink(n: Int): Int = if (n == 0) low else Range(low + 1, high).shrink(n - 1)
fun Range.shrinkR(n: Int): Int = if (n == 0) low else Range(low + 1, high).shrinkR(n - 1)
// each parameter has its warning, at its first call; the names of the new ones do not clash
tailrec fun three(n: Int, a: Range, b: Range, c: Int?): Int = when {
    n == 0 -> a.low + b.high + (c ?: 0)
    n % 2 == 0 -> three(n - 1, Range(b.low, n), Range(n, a.high), n)
    else -> three(n - 1, Range(n, 0), Range(0, n), 0)
}
fun threeR(n: Int, a: Range, b: Range, c: Int?): Int = when {
    n == 0 -> a.low + b.high + (c ?: 0)
    n % 2 == 0 -> threeR(n - 1, Range(b.low, n), Range(n, a.high), n)
    else -> threeR(n - 1, Range(n, 0), Range(0, n), 0)
}
class Steps : Scale() {
    override tailrec fun of(n: Int, by: Pair<Int, Int>): Int = if (n <= 0) by.first else of(n - by.second, by.first + n to by.second)
    fun ofR(n: Int, by: Pair<Int, Int>): Int = if (n <= 0) by.first else ofR(n - by.second, by.first + n to by.second)
}

// general advice: members that the function calls, a default value, a generic class, a `var` property, no property, null in between, a lambda with a parameter, with calls
fun measure(r: Range): Int = r.size() + r.mid
tailrec fun helped(n: Int, r: Range): Int = if (n == 0) measure(r) + listOf(1, 2).count { it > r.low } else helped(n - 1, Range(n, r.high))
fun helpedR(n: Int, r: Range): Int = if (n == 0) measure(r) + listOf(1, 2).count { it > r.low } else helpedR(n - 1, Range(n, r.high))
tailrec fun byDefault(n: Int, r: Range = Range(n, n + 1)): Int = if (n == 0) r.low else byDefault(n - 1)
fun byDefaultR(n: Int, r: Range = Range(n, n + 1)): Int = if (n == 0) r.low else byDefaultR(n - 1)
tailrec fun <T> boxed(n: Int, x: T, b: Box<T>): T = if (n == 0) b.v else boxed(n - 1, x, Box(x))
fun <T> boxedR(n: Int, x: T, b: Box<T>): T = if (n == 0) b.v else boxedR(n - 1, x, Box(x))
tailrec fun counted(n: Int, k: Counter): Int { k.c += 1; return if (n == 0) k.c else counted(n - 1, Counter(k.c + 1)) }
fun countedR(n: Int, k: Counter): Int { k.c += 1; return if (n == 0) k.c else countedR(n - 1, Counter(k.c + 1)) }
tailrec fun reused(n: Int, e: Empty): Int = if (n == 0) e.x() else reused(n - 1, Empty())
fun reusedR(n: Int, e: Empty): Int = if (n == 0) e.x() else reusedR(n - 1, Empty())
tailrec fun reset(n: Int, best: Int?): Int = if (n == 0) best ?: 0 else reset(n - 1, if (n == 9) null else n)
fun resetR(n: Int, best: Int?): Int = if (n == 0) best ?: 0 else resetR(n - 1, if (n == 9) null else n)
tailrec fun added(n: Int, k: Int, f: (Int) -> Int): Int = if (n == 0) f(1) else added(n - 1, k + 1) { it + n * k }
fun addedR(n: Int, k: Int, f: (Int) -> Int): Int = if (n == 0) f(1) else addedR(n - 1, k + 1) { it + n * k }
tailrec fun computed(n: Int, next: () -> Int): Int = if (n == 0) next() else computed(n - 1) { measure(Range(0, n)) }
fun computedR(n: Int, next: () -> Int): Int = if (n == 0) next() else computedR(n - 1) { measure(Range(0, n)) }

// silenced
@Suppress("TAILREC_ALLOCATES")
tailrec fun quiet(n: Int, r: Range): Int = if (n == 0) r.low else quiet(n - 1, Range(n, n))
tailrec fun quietCall(n: Int, r: Range): Int {
    if (n == 0) return r.low
    @Suppress("TAILREC_ALLOCATES")
    return quietCall(n - 1, Range(n, n))
}

fun slower(name: String, loop: () -> Int, recursion: () -> Int) =
    println("$name ${loop()} ${loop() == recursion()} ${allocsPerRun(10) { loop() } > allocsPerRun(10) { recursion() }}")

fun main() {
    val xs = List(100) { it * 2 }
    val r = Range(1, 2)
    slower("find", { find(xs, 38, Range(0, 99)) }, { findR(xs, 38, Range(0, 99)) })
    slower("sum", { sum(50) { it } }, { sumR(50) { it } })
    slower("last", { last(50) { 0 } }, { lastR(50) { 0 } })
    slower("largest", { largest(50, null) }, { largestR(50, null) })
    slower("text", { text(50, null) }, { textR(50, null) })
    slower("copied", { copied(50, Span(1, 2)) }, { copiedR(50, Span(1, 2)) })
    slower("fib", { fib(50, 0 to 1) }, { fibR(50, 0 to 1) })
    slower("named", { named(50, r) }, { namedR(50, r) })
    slower("shrink", { r.shrink(50) }, { r.shrinkR(50) })
    slower("three", { three(50, r, r, null) }, { threeR(50, r, r, null) })
    slower("of", { Steps().of(50, 0 to 2) }, { Steps().ofR(50, 0 to 2) })
    slower("helped", { helped(50, r) }, { helpedR(50, r) })
    slower("byDefault", { byDefault(50) }, { byDefaultR(50) })
    slower("boxed", { boxed(50, 3, Box(1)) }, { boxedR(50, 3, Box(1)) })
    slower("counted", { counted(50, Counter(0)) }, { countedR(50, Counter(0)) })
    slower("reused", { reused(50, Empty()) }, { reusedR(50, Empty()) })
    slower("reset", { reset(50, null) }, { resetR(50, null) })
    slower("added", { added(50, 1) { it } }, { addedR(50, 1) { it } })
    slower("computed", { computed(50) { 1 } }, { computedR(50) { 1 } })
    println("${quiet(3, r)} ${quietCall(3, r)}")
}
