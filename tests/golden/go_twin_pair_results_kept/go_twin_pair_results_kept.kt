// P-375 (Q868): the uses of a twin with Go results (`ReadRune_() (rune, int)`, go_twin_pair_results) that need the pair make it at the call, as for any
// function with pair results (P-349, "box canonical"): a kept value (`rt.MakePair(r.ReadRune_())`), a component read on the call, a nullable pair,
// a value of the call on a type parameter (the twin's call, P-345) and the function value `r::readRune` (an adapter that makes the pair of the function type).
import go.fmt.State
import go.io.RuneReader
import go.io.eof

class Runes(private val s: String) : RuneReader {
    private var i = 0
    override fun readRune(): Pair<Char, Int> {
        if (i >= s.length) throw eof!!
        return s[i++] to 1
    }
}

interface Source : RuneReader {
    fun name(): String
}

class Fixed(private val c: Char) : Source {
    override fun name() = "fixed"
    override fun readRune(): Pair<Char, Int> = Pair(c, 3)
}

// a pair that is kept: the one place that makes it
fun keep(r: Runes): Pair<Char, Int> {
    val p = r.readRune()
    println(p)
    return p
}

// a value of the call on a type parameter bounded by the Kotlin interface: the twin's call, its results made into the pair
fun <T : Source> pairOf(t: T): Pair<Char, Int> {
    val p = t.readRune()
    return p
}

// the twin's results as a nullable pair
fun maybe(s: Source, use: Boolean): Pair<Char, Int>? = if (use) s.readRune() else null

// a twin with a `try` (not the Go method itself, P-113): a `return` inside the `try` keeps the pair in a variable, as in any function with pair results (P-349)
class Parsed(private val text: String) : State {
    override fun write(p: ByteArray): Int = p.size
    override fun width(): Pair<Int, Boolean> {
        try {
            if (text.isEmpty()) throw IllegalArgumentException("empty")
            return text.length to true
        } catch (e: IllegalArgumentException) {
            return 0 to false
        }
    }
    override fun precision(): Pair<Int, Boolean> = Pair(0, false)
    override fun flag(c: Int): Boolean = false
}

fun describe(s: State): String {
    val (w, ok) = s.width()
    return "$w/$ok"
}

fun main() {
    val r = Runes("abcd")
    println(keep(r))
    println(pairOf(Fixed('t')))
    println(maybe(Fixed('m'), true))
    println(maybe(Fixed('m'), false))
    println(r.readRune().second)
    val p = r.readRune()
    println(p == Pair('c', 1))
    // a function value of the twin: the adapter makes the pair that the function type has
    val next: () -> Pair<Char, Int> = r::readRune
    println(next())
    val s: Source = Fixed('s')
    val viaInterface: () -> Pair<Char, Int> = s::readRune
    println(viaInterface())
    println(describe(Parsed("")))
    println(describe(Parsed("abc")))
    val (pw, pok) = Parsed("xy").width()
    println("$pw $pok")
}
