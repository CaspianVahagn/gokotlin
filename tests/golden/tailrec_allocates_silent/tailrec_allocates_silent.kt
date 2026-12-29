import go.testing.allocsPerRun

// P-817: no warning here. `..R` is the same function without `tailrec`. The first part: Go puts the value on the heap, or on none, in both forms, and the program counts it.
class Range(val low: Int, val high: Int) { fun kept(): Int { keep = this; return low } }
class Checked(val low: Int) { init { require(low >= 0) } }
class Cons(val v: Int, val next: Cons?)
value class Meters(val v: Int)
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area() = s }
fun interface Op { fun run(x: Int): Int }
interface Visitor { fun visit(r: Range): Int }
class Low : Visitor { override fun visit(r: Range) = r.low }
// the second implementation: `--prod` calls the only one of an interface directly, and then the loop is slower (missed)
class High : Visitor { override fun visit(r: Range) = r.high }
class One : Shape { override fun area() = 1 }
var keep: Range? = null
var step = 1
fun plusOne(x: Int) = x + 1

// the result, also of `Int?`, and what is stored, captured by what is stored, or given to what keeps it
tailrec fun result(n: Int, r: Range): Range = if (n == 0) r else result(n - 1, Range(n, r.high))
fun resultR(n: Int, r: Range): Range = if (n == 0) r else resultR(n - 1, Range(n, r.high))
tailrec fun largest(n: Int, best: Int?): Int? = if (n == 0) best else largest(n - 1, if (best == null || n > best) n else best)
fun largestR(n: Int, best: Int?): Int? = if (n == 0) best else largestR(n - 1, if (best == null || n > best) n else best)
tailrec fun composed(n: Int, f: (Int) -> Int): (Int) -> Int = if (n == 0) f else composed(n - 1) { f(it) + n }
fun composedR(n: Int, f: (Int) -> Int): (Int) -> Int = if (n == 0) f else composedR(n - 1) { f(it) + n }
tailrec fun reversed(n: Int, acc: Cons?): Cons? = if (n == 0) acc else reversed(n - 1, Cons(n, acc))
fun reversedR(n: Int, acc: Cons?): Cons? = if (n == 0) acc else reversedR(n - 1, Cons(n, acc))
tailrec fun stored(n: Int, r: Range, out: MutableList<Range>): Int { out += r; return if (n == 0) out.size else stored(n - 1, Range(n, n), out) }
fun storedR(n: Int, r: Range, out: MutableList<Range>): Int { out += r; return if (n == 0) out.size else storedR(n - 1, Range(n, n), out) }
tailrec fun captured(n: Int, r: Range, out: MutableList<() -> Int>): Int { if (n == 1) out += { r.low }; return if (n == 0) out[0]() else captured(n - 1, Range(n, n), out) }
fun capturedR(n: Int, r: Range, out: MutableList<() -> Int>): Int { if (n == 1) out += { r.low }; return if (n == 0) out[0]() else capturedR(n - 1, Range(n, n), out) }
tailrec fun byMember(n: Int, r: Range): Int = if (n == 0) r.kept() else byMember(n - 1, Range(n, n))
fun byMemberR(n: Int, r: Range): Int = if (n == 0) r.kept() else byMemberR(n - 1, Range(n, n))
tailrec fun swapped(n: Int, a: Range, b: Range): Range = if (n == 0) a else swapped(n - 1, b, Range(n, n))
fun swappedR(n: Int, a: Range, b: Range): Range = if (n == 0) a else swappedR(n - 1, b, Range(n, n))
// Go does not know who is called, or does not inline the constructor
tailrec fun visited(n: Int, r: Range, v: Visitor): Int = if (n == 0) v.visit(r) else visited(n - 1, Range(n, n), v)
fun visitedR(n: Int, r: Range, v: Visitor): Int = if (n == 0) v.visit(r) else visitedR(n - 1, Range(n, n), v)
tailrec fun area(n: Int, s: Shape): Int = if (n == 0) s.area() else area(n - 1, Sq(n))
fun areaR(n: Int, s: Shape): Int = if (n == 0) s.area() else areaR(n - 1, Sq(n))
tailrec fun sam(n: Int, o: Op): Int = if (n == 0) o.run(0) else sam(n - 1, Op { it + n })
fun samR(n: Int, o: Op): Int = if (n == 0) o.run(0) else samR(n - 1, Op { it + n })
tailrec fun validated(n: Int, c: Checked): Int = if (n == 0) c.low else validated(n - 1, Checked(n))
fun validatedR(n: Int, c: Checked): Int = if (n == 0) c.low else validatedR(n - 1, Checked(n))
// in a loop of the source Go needs the heap for the calls, too
tailrec fun inLoop(n: Int, r: Range): Int { for (i in 1..3) if (n > 0) return inLoop(n - i, Range(n, n)); return r.low }
fun inLoopR(n: Int, r: Range): Int { for (i in 1..3) if (n > 0) return inLoopR(n - i, Range(n, n)); return r.low }
// nothing on the heap: no capture, a function, a value class, the same object, numbers, a parameter that is not read
tailrec fun constant(n: Int, f: (Int) -> Int): Int = if (n == 0) f(0) else constant(n - 1) { it + step }
fun constantR(n: Int, f: (Int) -> Int): Int = if (n == 0) f(0) else constantR(n - 1) { it + step }
tailrec fun reference(n: Int, f: (Int) -> Int): Int = if (n == 0) f(0) else reference(n - 1, ::plusOne)
fun referenceR(n: Int, f: (Int) -> Int): Int = if (n == 0) f(0) else referenceR(n - 1, ::plusOne)
tailrec fun value(n: Int, m: Meters): Int = if (n == 0) m.v else value(n - 1, Meters(m.v + n))
fun valueR(n: Int, m: Meters): Int = if (n == 0) m.v else valueR(n - 1, Meters(m.v + n))
tailrec fun same(n: Int, r: Range, b: Int?): Int = if (n == 0) r.low + (b ?: 0) else same(n - 1, r, b)
fun sameR(n: Int, r: Range, b: Int?): Int = if (n == 0) r.low + (b ?: 0) else sameR(n - 1, r, b)
tailrec fun unread(n: Int, f: () -> Int): Int = if (n == 0) 7 else unread(n - 1) { n }
fun unreadR(n: Int, f: () -> Int): Int = if (n == 0) 7 else unreadR(n - 1) { n }
tailrec fun toDefault(n: Int, r: Range, k: Int = r.low): Int = if (n == 0) k else toDefault(n - 1, Range(n, n))
fun toDefaultR(n: Int, r: Range, k: Int = r.low): Int = if (n == 0) k else toDefaultR(n - 1, Range(n, n))

// The second part: missed. The loop allocates more here, too, but the compiler does not know it or knows nothing to write instead.
tailrec fun depth(n: Int, acc: Cons?): Int = if (n == 0) acc!!.v else depth(n - 1, Cons(n, acc))
fun depthR(n: Int, acc: Cons?): Int = if (n == 0) acc!!.v else depthR(n - 1, Cons(n, acc))
fun next(r: Range) = Range(r.low + 1, r.high)
tailrec fun byFunction(n: Int, r: Range): Int = if (n == 0) r.low else byFunction(n - 1, next(r))
fun byFunctionR(n: Int, r: Range): Int = if (n == 0) r.low else byFunctionR(n - 1, next(r))
tailrec fun any(n: Int, x: Any): Int = if (n == 0) (if (x is Int) x else 0) else any(n - 1, n * 300)
fun anyR(n: Int, x: Any): Int = if (n == 0) (if (x is Int) x else 0) else anyR(n - 1, n * 300)
tailrec fun list(n: Int, xs: List<Int>): Int = if (n == 0) xs[0] else list(n - 1, listOf(n, xs[0]))
fun listR(n: Int, xs: List<Int>): Int = if (n == 0) xs[0] else listR(n - 1, listOf(n, xs[0]))

fun slower(name: String, loop: () -> Int, recursion: () -> Int) =
    println("$name ${loop()} ${loop() == recursion()} ${allocsPerRun(10) { loop() } > allocsPerRun(10) { recursion() }}")

fun main() {
    val r = Range(1, 2)
    slower("result", { result(50, r).low }, { resultR(50, r).low })
    slower("largest", { largest(50, null) ?: 0 }, { largestR(50, null) ?: 0 })
    slower("composed", { composed(50) { it }(0) }, { composedR(50) { it }(0) })
    slower("reversed", { reversed(50, null)!!.v }, { reversedR(50, null)!!.v })
    slower("stored", { stored(50, r, ArrayList()) }, { storedR(50, r, ArrayList()) })
    slower("captured", { captured(50, r, ArrayList()) }, { capturedR(50, r, ArrayList()) })
    slower("byMember", { byMember(50, r) }, { byMemberR(50, r) })
    slower("swapped", { swapped(50, r, r).low }, { swappedR(50, r, r).low })
    slower("visited", { visited(50, r, Low()) + visited(5, r, High()) }, { visitedR(50, r, Low()) + visitedR(5, r, High()) })
    slower("area", { area(50, Sq(1)) + area(0, One()) }, { areaR(50, Sq(1)) + areaR(0, One()) })
    slower("sam", { sam(50) { it } }, { samR(50) { it } })
    slower("validated", { validated(50, Checked(1)) }, { validatedR(50, Checked(1)) })
    slower("inLoop", { inLoop(50, r) }, { inLoopR(50, r) })
    slower("constant", { constant(50) { it } }, { constantR(50) { it } })
    slower("reference", { reference(50) { it } }, { referenceR(50) { it } })
    slower("value", { value(50, Meters(1)) }, { valueR(50, Meters(1)) })
    slower("same", { same(50, r, 4) }, { sameR(50, r, 4) })
    slower("unread", { unread(50) { 1 } }, { unreadR(50) { 1 } })
    slower("toDefault", { toDefault(50, r) }, { toDefaultR(50, r) })
    println("missed")
    slower("depth", { depth(50, null) }, { depthR(50, null) })
    slower("byFunction", { byFunction(50, r) }, { byFunctionR(50, r) })
    slower("any", { any(50, 1) }, { anyR(50, 1) })
    slower("list", { list(50, listOf(1)) }, { listR(50, listOf(1)) })
}
