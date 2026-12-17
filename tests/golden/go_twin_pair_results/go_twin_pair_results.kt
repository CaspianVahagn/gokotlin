// P-375 (Q868): the Kotlin twin of a member that implements a Go method with several values has the Go results of the pair's components, as P-349 gives a
// Kotlin function whose root declares a `Pair`: `ReadRune_() (rune, int)`. Its form is the stub's alone (the root of the member is the Go interface method),
// the same in every compilation. The Go method `ReadRune() (rune, int, error)` passes the twin's results on and a Kotlin caller reads them directly
// (`c, n := r.ReadRune_()`): no `rt.Pair[int32, int]` is made in this program (the `.escape` pin). Go callers (`regexp.MatchReader`) call the Go method.
// The uses that keep the pair: go_twin_pair_results_kept.
import go.fmt.State
import go.io.RuneReader
import go.io.eof
import go.regexp.mustCompile

class Runes(private val s: String) : RuneReader {
    private var i = 0
    override fun readRune(): Pair<Char, Int> {
        if (i >= s.length) throw eof!!
        return s[i++] to 1
    }
}

// a Kotlin interface that extends the Go interface declares the twin `ReadRune_() (rune, int)` in its Go interface
interface Source : RuneReader {
    fun name(): String
}

// a Kotlin interface that declares the member again: its Go interface has the twin with the stub's form as well
interface Constant : RuneReader {
    override fun readRune(): Pair<Char, Int>
}

class Dots : Constant {
    override fun readRune(): Pair<Char, Int> = Pair('k', 2)
}

fun stepOf(c: Constant): Int {
    val (_, n) = c.readRune()
    return n
}

// an open class: the Go method calls the twin through `self`, so that an override runs
open class Letters(private val s: String) : Source {
    protected var i = 0
    override fun name() = "letters"
    override fun readRune(): Pair<Char, Int> {
        while (i < s.length && !s[i].isLetter()) i++
        if (i >= s.length) throw eof!!
        return Pair(s[i++], 1)
    }

    // a call of its own member goes through `self`
    fun twice(): Int {
        val (_, a) = readRune()
        val (_, b) = readRune()
        return a + b
    }
}

class Upper(s: String) : Letters(s) {
    override fun name() = "upper"
    override fun readRune(): Pair<Char, Int> {
        val (c, n) = super.readRune()
        return (if (c in 'a'..'z') c - 32 else c) to n
    }
}

// destructuring through the Kotlin interface, one component dropped
fun first(src: Source): Char {
    val (c, _) = src.readRune()
    return c
}

// `return r.readRune()` of a function with the same Go results passes them on
fun forward(r: Runes): Pair<Char, Int> = r.readRune()

// a type parameter bounded by the Kotlin interface: the frontend names the Go method, so the destructuring is the Go call (P-345)
fun <T : Source> width(t: T): Int {
    val (_, n) = t.readRune()
    return n
}

// a Go method with two values and no `error` (fmt.State's `Width() (int, bool)`): the member of a final class whose body has no `try` is the Go method itself
// (P-113, go_multi_override); the one of an open class is the twin, and the Go method returns the twin's results as they are (a `try`: go_twin_pair_results_kept)
open class Spec(private val w: Int) : State {
    override fun write(p: ByteArray): Int = p.size
    override fun width(): Pair<Int, Boolean> = w to (w > 0)
    override fun precision(): Pair<Int, Boolean> = Pair(0, false)
    override fun flag(c: Int): Boolean = false
}

fun describe(s: State): String {
    val (w, ok) = s.width()
    return "$w/$ok"
}

fun main() {
    val r = Runes("abc")
    val (c, n) = r.readRune()
    println("$c $n")
    val (d, m) = forward(r)
    println("$d $m")
    println(first(Letters("1x2")))
    println(first(Upper("1y2")))
    println(width(Upper("q")))
    println(Upper("a-b").twice())
    // the twin as a statement drops its results
    r.readRune()
    // Go calls the Go method `ReadRune() (rune, int, error)`
    println(mustCompile("b+").matchReader(Runes("abbc")))
    println(mustCompile("B").matchReader(Upper("1a2b")))
    println(describe(Spec(4)))
    val (kc, kn) = Dots().readRune()
    println("$kc $kn")
    println(mustCompile("k").matchReader(Dots()))
    println(stepOf(Dots()))
    // a Kotlin call through the Go interface is the Go call; the member's exception is its error, which the destructuring throws again
    val g: RuneReader = Runes("z")
    val (e, k) = g.readRune()
    println("$e $k")
    try {
        val (f, h) = g.readRune()
        println("$f $h")
    } catch (x: Exception) {
        println("eof: ${x.message}")
    }
}
