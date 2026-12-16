// P-331 (MK-22): `val (a, b) = f(..)` of an inline `f` that builds its Pair / Triple at every exit makes no tuple: the exits assign the components.

inline fun divMod(a: Int, b: Int): Pair<Int, Int> = Pair(a / b, a % b)

// returns from inside a loop: the inlined body is a `for { ...; break }`; the callee's `w` is named like the caller's component (temporaries)
inline fun indentWidth(bs: ByteArray, currentPos: Int): Pair<Int, Int> {
    var w = 0
    var i = currentPos
    while (i < bs.size) {
        val b = bs[i]
        if (b == ' '.code.toByte()) {
            w++
        } else if (b == '\t'.code.toByte()) {
            w += 4 - w % 4
        } else {
            break
        }
        i++
    }
    if (i == bs.size) return -1 to -1
    return Pair(w, i)
}

// the same without a name clash: the exits assign the components themselves
inline fun firstNonSpace(bs: ByteArray): Pair<Int, Byte> {
    for (k in bs.indices) {
        if (bs[k] != ' '.code.toByte()) return Pair(k, bs[k])
    }
    return Pair(-1, 0)
}

fun log(tag: String): Int {
    println("eval $tag")
    return tag.length
}

// both arguments run once, in source order, also when one component is `_`
inline fun traced(): Pair<Int, String> = Pair(log("first"), "second:" + log("second!"))

inline fun classify(n: Int): Pair<String, Int> =
    if (n < 0) "neg" to -n else when {
        n == 0 -> "zero" to 0
        else -> "pos" to n
    }

inline fun parse(s: String): Pair<Int, Int> {
    val comma = s.indexOf(',')
    if (comma < 0) throw IllegalArgumentException("no comma in '$s'")
    return Pair(s.substring(0, comma).toInt(), s.substring(comma + 1).toInt())
}

inline fun thirds(x: Int): Triple<Int, Int, Int> = Triple(x / 3, x / 3 + 1, x % 3)

// an inline function whose exit is another inline call
inline fun byThree(x: Int): Pair<Int, Int> = divMod(x, 3)

inline fun <T> withNull(x: T): Pair<T, T?> = Pair(x, null)

// a lambda of the call site declares a name of a component: temporaries
inline fun <R> measured(s: String, f: (Int) -> R): Pair<R, Int> = Pair(f(s.length), s.length)

var finallyRuns = 0

// exits in a try / catch with a finally
inline fun guarded(s: String): Pair<Int, String> {
    try {
        if (s.isEmpty()) return Pair(0, "empty")
        return Pair(s.toInt(), "ok")
    } catch (e: NumberFormatException) {
        return Pair(-1, "bad")
    } finally {
        finallyRuns++
    }
}

// a destructuring inside an inline function that is itself inlined
inline fun swapped(a: Int, b: Int): Pair<Int, Int> {
    val (x, y) = divMod(a, b)
    return Pair(y, x)
}

fun <T> pairUp(x: T): String {
    val (a, b) = run { x to listOf(x) }
    return "$a $b"
}

// a non-local return in the lambda of `run` is no exit of the pair
fun early(xs: List<Int>): Int {
    val (q, r) = run {
        if (xs.isEmpty()) return -1
        divMod(xs[0], 2)
    }
    return q * 10 + r
}

fun main() {
    val (q, r) = divMod(17, 5)
    println("$q $r")
    val line = "  \tx".encodeToByteArray()
    val (w, pos) = indentWidth(line, 0)
    println("$w $pos")
    val (w2, pos2) = indentWidth("   ".encodeToByteArray(), 0)
    println("$w2 $pos2")
    val (at, ch) = firstNonSpace("  k".encodeToByteArray())
    println("$at $ch")
    val (none, zero) = firstNonSpace("  ".encodeToByteArray())
    println("$none $zero")
    val (n1, s1) = traced()
    println("$n1 $s1")
    val (_, s2) = traced()
    println(s2)
    for (n in listOf(-4, 0, 9)) {
        val (kind, size) = classify(n)
        println("$kind $size")
    }
    val (x, y) = parse("12,30")
    println(x + y)
    try {
        val (bad, _) = parse("1230")
        println(bad)
    } catch (e: IllegalArgumentException) {
        println("caught: ${e.message}")
    }
    val (t1, t2, t3) = thirds(10)
    println("$t1 $t2 $t3")
    var sum = 0
    for (k in 1..4) {
        val (d, m) = byThree(k * 7)
        sum += d * 10 + m
    }
    println(sum)
    val (some, nothing) = withNull("v")
    println("$some $nothing")
    val (res, len) = measured("abc") {
        val res = it * 2
        res + 1
    }
    println("$res $len")
    val (q2, unused) = divMod(9, 2)
    println(q2)
    val (n, why) = guarded("12")
    println("$n $why")
    val (n2, why2) = guarded("x")
    println("$n2 $why2")
    val (n3, why3) = guarded("")
    println("$n3 $why3 $finallyRuns")
    val (sw1, sw2) = swapped(7, 2)
    println("$sw1 $sw2")
    println(pairUp("t"))
    println(early(listOf(9)))
    println(early(emptyList()))
    val (num: Number, any: Any) = divMod(9, 4)
    println("$num $any")
    val (c, e) = if (n > 3) divMod(10, 3) else divMod(20, 3)
    println("$c $e")
}
