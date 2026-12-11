// P-228 (Q579): the box of a value class whose value is no Go scalar (`value class Ids(val xs: List<Int>)`, the Go box `*Ids` of a `type Ids []int`; a
// map, a set) given as a `T` where Kotlin expects an interface (`rt.Widen[Named](t)`) or `Any` is the value `Ids`, as for a scalar box since P-222:
// `n is Ids` holds, null is the nil interface. The way back to `T` boxes the value again. A spread of an `Array<Ids?>` into a `vararg Named?` /
// `vararg Any?` is `rt.WidenList`, which holds the values the same way (P-224 reported it before). A `T` as an `Any?` and the operand of `is` / `as` /
// `when` of a `T` is `rt.Erase(t)`, which gives the value the same way (P-218).
interface Named {
    fun name(): String
}

value class Ids(val xs: List<Int>) : Named {
    override fun name(): String = "ids " + xs.size
}

value class Lookup(val m: Map<String, Int>) : Named {
    override fun name(): String = "lookup " + m.size
}

value class Tags(val s: Set<String>) : Named {
    override fun name(): String = "tags " + s.size
}

class Tag(val s: String) : Named {
    override fun name(): String = "tag " + s
}

fun takeNamed(n: Named?): String = when (n) {
    null -> "null"
    is Ids -> "Ids(" + n.xs + ")"
    is Lookup -> "Lookup(" + n.m + ")"
    is Tags -> "Tags(" + n.s + ")"
    else -> "other " + n.name()
}

fun takeAny(a: Any?): String = if (a == null) "null" else if (a is Ids) "Ids " + (a == Ids(listOf(1))) else if (a is Tags) "Tags" else "other"

fun <T : Named?> gen(t: T): String = takeNamed(t)

fun <T : Named?> isIds(t: T): Boolean {
    val n: Named? = t
    return n is Ids
}

fun <T> genAny(t: T): String = takeAny(t)

fun <T> local(t: T): String {
    val a: Any? = t
    return takeAny(a)
}

fun <T> tests(t: T): String {
    val w = when (t) {
        is Ids -> "ids"
        else -> "other"
    }
    return "" + (t is Ids) + " " + w + " " + (if (t != null) (t as Ids).xs else "-")
}

fun <T : Named?> listed(t: T): String {
    val xs = mutableListOf<Named?>(Tag("a"))
    xs.add(t)
    return takeNamed(xs[1])
}

fun <T : Named?> result(t: T): Named? = t

// after `n = t` the interface variable is read as a `T` again: the box of the value
fun <T : Named?> back(t: T): String {
    var n: Named? = Tag("r")
    n = t
    return gen<T>(n) + " " + takeNamed(n)
}

fun <T : Any> widen(xs: List<T>): List<Any> = xs

fun <U> viaDnn(u: U): String = if (u != null) takeAny(widen(listOf(u))[0]) else "null"

fun names(vararg ns: Named?): String = ns.joinToString(" ") { takeNamed(it) }

fun anys(vararg xs: Any?): String = xs.joinToString(" ") { takeAny(it) }

fun main() {
    println(gen<Ids?>(Ids(listOf(1))) + " " + gen<Ids?>(null) + " " + isIds<Ids?>(Ids(listOf(1))) + " " + isIds<Ids?>(null) + " " + gen(Ids(listOf(3))))
    println(gen<Lookup?>(Lookup(mapOf("a" to 1))) + " " + gen<Tags?>(Tags(setOf("x"))) + " " + gen<Tag?>(Tag("t")) + " " + gen<Tag?>(null))
    println(genAny<Ids?>(Ids(listOf(1))) + " " + genAny<Ids?>(Ids(listOf(2))) + " " + genAny<Ids?>(null) + " " + genAny<Tags?>(Tags(setOf())))
    println(local<Ids?>(Ids(listOf(1))) + " " + tests<Ids?>(Ids(listOf(8))) + " " + tests<Ids?>(null))
    println(listed<Ids?>(Ids(listOf(5))) + " " + listed<Ids?>(null) + " " + takeNamed(result<Ids?>(Ids(listOf(6)))) + " " + (result<Ids?>(null) == null))
    println(back<Ids?>(Ids(listOf(7))) + " " + back<Ids?>(null))
    println(viaDnn<Ids?>(Ids(listOf(1))) + " " + viaDnn<Ids?>(null))
    val arr = arrayOf<Ids?>(Ids(listOf(1, 2)), null)
    println(names(*arr) + " | " + anys(*arr) + " | " + names(Tag("t"), *arr))
    val lookups = arrayOf<Lookup?>(null, Lookup(mapOf("b" to 2)))
    println(names(*lookups))
}
