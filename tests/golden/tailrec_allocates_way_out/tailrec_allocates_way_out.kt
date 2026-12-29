import go.testing.allocsPerRun

// P-817: the functions of tailrec_allocates with what each warning says to write, word for word: no warning is left, and no round allocates. The results are the same.
class Range(val low: Int, val high: Int) {
    val mid: Int get() = (low + high) / 2
    fun size() = high - low
}
class Empty { fun x() = 1 }
open class Scale { open fun of(n: Int, by: Pair<Int, Int>): Int = n }

// Replace 'r: Range' by 'low: Int, high: Int'
tailrec fun find(xs: List<Int>, wanted: Int, low: Int, high: Int): Int {
    if (low > high) return -1
    val mid = (low + high) / 2
    if (xs[mid] == wanted) return mid
    return if (xs[mid] < wanted) find(xs, wanted, mid + 1, high) else find(xs, wanted, low, mid - 1)
}
// Replace 'then: (Int) -> Int' by the result so far, 'result: Int'
tailrec fun sum(n: Int, result: Int): Int = if (n == 0) result else sum(n - 1, result + n)
// Replace 'next: () -> Int' by its value, 'next: Int'
tailrec fun last(n: Int, next: Int): Int = if (n == 0) next else last(n - 1, n)
// Replace 'best: Int?' by 'best: Int' with a start value instead of null
tailrec fun largest(n: Int, best: Int): Int = if (n == 0) best else largest(n - 1, if (n > best) n else best)
// Replace 's: String?' by 's: String' with a start value instead of null
tailrec fun text(n: Int, s: String): Int = if (n == 0) s.length else text(n - 1, "abc")
// Replace 's: Span' by 'from: Int, to: Int'
tailrec fun copied(n: Int, from: Int, to: Int): Int = if (n == 0) from else copied(n - 1, to, n)
// Replace 'p: Pair<Int, Int>' by 'first: Int, second: Int'
tailrec fun fib(n: Int, first: Int, second: Int): Int = if (n == 0) first else fib(n - 1, second, first + second)
// Replace 'r: Range' by 'low: Int, high: Int'
tailrec fun named(n: Int, low: Int, high: Int): Int { if (n == 0) return low; return named(n - 1, high, n) }
// Replace the receiver 'Range' by the parameters 'low: Int, high: Int'
tailrec fun shrink(low: Int, high: Int, n: Int): Int = if (n == 0) low else shrink(low + 1, high, n - 1)
// Replace 'a: Range' by 'aLow: Int, aHigh: Int'. Replace 'b: Range' by 'bLow: Int, bHigh: Int'. Replace 'c: Int?' by 'c: Int' with a start value instead of null
tailrec fun three(n: Int, aLow: Int, aHigh: Int, bLow: Int, bHigh: Int, c: Int): Int = when {
    n == 0 -> aLow + bHigh + c
    n % 2 == 0 -> three(n - 1, bLow, n, n, aHigh, n)
    else -> three(n - 1, n, 0, 0, n, 0)
}
class Steps : Scale() {
    // Let it call a private 'tailrec' function, and there replace 'by: Pair<Int, Int>' by 'first: Int, second: Int'
    override fun of(n: Int, by: Pair<Int, Int>): Int = steps(n, by.first, by.second)
    private tailrec fun steps(n: Int, first: Int, second: Int): Int = if (n <= 0) first else steps(n - second, first + n, second)
}

// Pass its properties 'low', 'high' as parameters instead
fun measure(r: Range): Int = r.size() + r.mid
tailrec fun helped(n: Int, low: Int, high: Int): Int = if (n == 0) measure(Range(low, high)) + listOf(1, 2).count { it > low } else helped(n - 1, n, high)
tailrec fun byDefault(n: Int, low: Int = n, high: Int = n + 1): Int = if (n == 0) low else byDefault(n - 1)
// Pass its property 'v' as a parameter instead
tailrec fun <T> boxed(n: Int, x: T, v: T): T = if (n == 0) v else boxed(n - 1, x, x)
// Pass the values that it is made of as parameters instead
tailrec fun counted(n: Int, k: Int): Int { val c = k + 1; return if (n == 0) c else counted(n - 1, c + 1) }
// Make one 'Empty' before the first call and pass it on
tailrec fun reused(n: Int, e: Empty): Int = if (n == 0) e.x() else reused(n - 1, e)
// Pass it as 'Int' instead, with a 'Boolean' parameter that says whether there is a value
tailrec fun reset(n: Int, best: Int, found: Boolean): Int = if (n == 0) (if (found) best else 0) else reset(n - 1, n, n != 9)
// Pass what it captures ('n', 'k') as parameters instead
tailrec fun added(n: Int, k: Int, lastN: Int, lastK: Int): Int = if (n == 0) 1 + lastN * lastK else added(n - 1, k + 1, n, k)
// Pass the value that it computes as a parameter instead
tailrec fun computed(n: Int, next: Int): Int = if (n == 0) next else computed(n - 1, measure(Range(0, n)))
// leave out 'tailrec' if the depth is always small
fun shallow(n: Int, r: Range): Int = if (n == 0) r.low else shallow(n - 1, Range(n, r.high))

fun show(name: String, f: () -> Int) = println("$name ${f()} ${allocsPerRun(10) { f() }}")

fun main() {
    val xs = List(100) { it * 2 }
    show("find") { find(xs, 38, 0, 99) }
    show("sum") { sum(50, 0) }
    show("last") { last(50, 0) }
    show("largest") { largest(50, 0) }
    show("text") { text(50, "") }
    show("copied") { copied(50, 1, 2) }
    show("fib") { fib(50, 0, 1) }
    show("named") { named(50, 1, 2) }
    show("shrink") { shrink(1, 2, 50) }
    show("three") { three(50, 1, 2, 1, 2, 0) }
    show("of") { Steps().of(50, 0 to 2) }
    show("helped") { helped(50, 1, 2) }
    show("byDefault") { byDefault(50) }
    show("boxed") { boxed(50, 3, 1) }
    show("counted") { counted(50, 0) }
    show("reused") { reused(50, Empty()) }
    show("reset") { reset(50, 0, false) }
    show("added") { added(50, 1, 0, 0) }
    show("computed") { computed(50, 1) }
    show("shallow") { shallow(50, Range(1, 2)) }
}
