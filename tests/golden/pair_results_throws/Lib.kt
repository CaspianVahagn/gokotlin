package lib

import kotlinx.coroutines.delay

// P-363 (ADR-0055 phase 3): a `@Throws` function with a `Pair` / `Triple` result has the Go results of the components and the error: the wrapper
// `func ParsePair(s string) (string, int, error)` runs the body `parsePair(s) (string, int)` under `rt.Try2`. Kotlin code of this package calls the body,
// Kotlin code of another package the wrapper, whose error it throws again (`rt.MustValues2(lib.ParsePair(s))`).

class Invalid(message: String) : Exception(message)

interface Node { fun name(): String }
class Leaf(val label: String) : Node { override fun name() = "leaf $label" }

// top-level: `(string, int, error)`
@Throws(Invalid::class)
fun parsePair(s: String): Pair<String, Int> {
    val i = s.indexOf('=')
    if (i < 0) throw Invalid("no '=' in '$s'")
    return s.substring(0, i) to s.substring(i + 1).toInt()
}

// a Triple: `(string, int, bool, error)` under `rt.Try3`
@Throws(Invalid::class)
fun parseTriple(s: String): Triple<String, Int, Boolean> {
    val (k, v) = parsePair(s)
    return Triple(k, v, v > 0)
}

// nullable with the niche `Node`: `(Node, int, error)`, null is `nil, 0, nil`
@Throws(Invalid::class)
fun nodeOf(s: String): Pair<Node, Int>? {
    if (s.isEmpty()) return null
    if (s == "!") throw Invalid("bang")
    return Leaf(s) to s.length
}

// nullable with the `ok` flag: `(string, int, bool, error)`
@Throws(Invalid::class)
fun entryOf(s: String): Pair<String, Int>? = if (s.isEmpty()) null else parsePair(s)

// a nullable Triple with the flag: four values and the error, `rt.Try4`
@Throws(Invalid::class)
fun tripleOf(s: String): Triple<String, Int, Long>? {
    if (s.isEmpty()) return null
    val (k, v) = parsePair(s)
    return Triple(k, v, v.toLong() * 2)
}

// a generic function (P-139): the wrapper has the type parameters of the body
@Throws(Invalid::class)
fun <T> firstAnd(xs: List<T>, n: Int): Pair<T, Int> {
    if (xs.isEmpty()) throw Invalid("empty list")
    return xs[0] to n
}

// a member of a final class: `func (p *Parser) Split(s string) (string, string, error)`
class Parser(val sep: Char) {
    @Throws(Invalid::class)
    fun split(s: String): Pair<String, String> {
        val i = s.indexOf(sep)
        if (i < 0) throw Invalid("no '$sep' in '$s'")
        return s.substring(0, i) to s.substring(i + 1)
    }
}

// suspend: `rt.TryCtx2(ctx, ...)`, the nullable `ok` form `rt.TryCtx3`
@Throws(Invalid::class)
suspend fun fetch(s: String): Pair<String, Int> {
    delay(1)
    return parsePair(s)
}

@Throws(Invalid::class)
suspend fun fetchEntry(s: String): Pair<String, Int>? {
    delay(1)
    return entryOf(s)
}

// `return g()` of a `@Throws` function in its own package passes the body's results on
@Throws(Invalid::class)
fun again(s: String): Pair<String, Int> = parsePair(s)

// Kotlin code of this package calls the bodies: `_, v := parsePair(x)`, a reference makes the pair of the function type
fun sameSum(xs: List<String>): Int {
    var total = 0
    for (x in xs) {
        try {
            val (_, v) = parsePair(x)
            total += v
        } catch (e: Invalid) {
            total -= 1
        }
    }
    val ref = ::parsePair
    total += ref("r=100").second
    val split = Parser(':')::split
    total += split("a:bc").second.length
    return total
}
