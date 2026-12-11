class Plan(val n: Int)

// P-190: a Pair / Triple widened to a nullable component type. `String?` and `Int?` are boxes (`*string`, `*int`): the component is boxed, not
// type-asserted (which panicked); a class is a pointer already and stays the same pointer.
fun plan(fail: Boolean): Pair<Plan?, String?> {
    if (fail) return Pair(null, "refused")
    return Pair(Plan(1), null)
}

fun counts(): Pair<Int?, String?> = Pair(3, "x")

fun zeros(): Pair<Int?, String?> = 0 to ""

fun tri(p: Plan): Triple<Int?, String?, Plan?> = Triple(1, "two", p)

fun others(): Triple<Double?, Boolean?, Char?> = Triple(1.5, false, 'c')

fun fromVar(): Pair<Int?, String?> {
    val p = Pair(4, "four")
    return p
}

fun maybe(none: Boolean): Pair<Int, String>? = if (none) null else Pair(7, "seven")

fun show(p: Pair<Int?, String?>?): String = if (p == null) "none" else "${p.first} ${p.second} ${p.first == null}"

fun main() {
    val (p, problem) = plan(true)
    println("${p == null} $problem")
    val (q, none) = plan(false)
    println("${q?.n} $none")
    println(counts())
    val (z, e) = zeros()
    println("${z == null} ${z!! + 1} [$e] ${e == null}")
    val shared = Plan(3)
    val t = tri(shared)
    println("${t.first} ${t.second} ${t.third === shared}")
    println(others())
    println(fromVar())
    println(show(Pair(5, "five")))
    println(show(maybe(false)))
    println(show(maybe(true)))
}
