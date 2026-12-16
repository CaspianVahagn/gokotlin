// P-331 (MK-22), the negative cases: a Pair that is kept, passed, compared or not built at every exit of the inline function stays a Pair.

val seen = mutableListOf<Pair<Int, Int>>()

inline fun divMod(a: Int, b: Int): Pair<Int, Int> = Pair(a / b, a % b)

// the pair escapes into a list before it is returned: the exit is a variable, not a literal
inline fun remembered(a: Int, b: Int): Pair<Int, Int> {
    val p = Pair(a, b)
    seen.add(p)
    return p
}

// one exit returns a pair that already exists
inline fun orDefault(useIt: Boolean, p: Pair<Int, Int>): Pair<Int, Int> = if (useIt) p else Pair(0, 0)

fun notInline(a: Int): Pair<Int, Int> = Pair(a, a * a)

fun main() {
    // not destructured: the pair is the value
    val p = divMod(7, 2)
    println(p)
    println(p == Pair(3, 1))
    val (a, b) = remembered(1, 2)
    println("$a $b ${seen.size}")
    val given = 5 to 6
    val (c, d) = orDefault(seen.isNotEmpty(), given)
    println("$c $d")
    val (e, f) = orDefault(seen.isEmpty(), given)
    println("$e $f")
    val (g, h) = notInline(4)
    println("$g $h")
}
