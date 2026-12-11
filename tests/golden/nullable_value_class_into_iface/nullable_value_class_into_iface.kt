// P-226 (Q575): a nullable value class (`l: Label?`, the Go box `*Label`) given where Kotlin expects an interface of the program (`Named?`) holds the value
// `Label`, or the nil interface for null (`rt.BoxValue[Named](l)`): storing the box would make `n is Label` false and `n as Label` fail. The same for a nullable
// enum that implements the interface, and for a value class whose value is no Go scalar (a list).
interface Named {
    fun name(): String
}

value class Label(val s: String) : Named {
    override fun name(): String = "label " + s
}

value class Ids(val xs: List<Int>) : Named {
    override fun name(): String = "ids " + xs.size
}

enum class Color : Named {
    RED, GREEN;

    override fun name(): String = "color " + ordinal
}

class Tag(val s: String) : Named {
    override fun name(): String = "tag " + s
}

fun takeNamed(n: Named?): String = when (n) {
    null -> "null"
    is Label -> "Label(" + n.s + ")"
    is Ids -> "Ids(" + n.xs + ")"
    else -> "other " + n.name()
}

fun cast(n: Named?): String = if (n == null) "null" else (n as Label).s + " " + n.name()

fun result(l: Label?): Named? = l

fun branch(l: Label?, b: Boolean): Named? = if (b) l else Tag("t")

fun lam(l: Label?): String {
    val f: () -> Named? = { l }
    return takeNamed(f())
}

fun adapted(l: Label?): String {
    val g: () -> Label? = { l }
    val f: () -> Named? = g
    return takeNamed(f())
}

fun paired(p: Pair<Label?, Int>): String {
    val q: Pair<Named?, Int> = p
    return takeNamed(q.first)
}

class Holder(var n: Named?)

fun prop(l: Label?): String {
    val h = Holder(l)
    val a = takeNamed(h.n)
    h.n = null
    h.n = l
    return a + " " + takeNamed(h.n)
}

fun reassigned(l: Label?): String {
    var n: Named? = Tag("x")
    n = l
    return takeNamed(n)
}

fun isNullableLabel(n: Named?): Boolean = n is Label?

fun asNullableLabel(n: Named?): Label? = n as Label?

fun safeAsLabel(n: Named?): Label? = n as? Label

fun back(l: Label?): String {
    val n: Named? = l
    var m: Named? = Tag("x")
    m = l
    val c: Label? = m
    val any: Any? = l
    val d = any as Label?
    val eq = n == Label("a")
    return "" + eq + " " + asNullableLabel(n)?.s + " " + safeAsLabel(n)?.s + " " + c?.s + " " + isNullableLabel(n) + " " + d?.s
}

fun listOps(l: Label?): String {
    val xs = mutableListOf<Named?>()
    xs.add(l)
    xs.add(Tag("a"))
    xs[1] = l
    xs.set(1, l)
    xs.add(0, l)
    return takeNamed(xs[0]) + " " + takeNamed(xs[1]) + " " + takeNamed(xs[2]) + " " + xs.contains(l) + " " + xs.indexOf(l) + " " + xs.remove(l) + " " + xs.size
}

fun mapOps(l: Label?): String {
    val m = mutableMapOf<String, Named?>()
    m["k"] = l
    m.put("j", l)
    return takeNamed(m["k"]) + " " + takeNamed(m["j"]) + " " + takeNamed(m.getOrDefault("x", l))
}

fun literals(l: Label?): String {
    val xs = listOf<Named?>(l, Tag("b"))
    val arr = arrayOf<Named?>(l)
    val m = mapOf<String, Named?>("k" to l)
    return takeNamed(xs[0]) + " " + takeNamed(arr[0]) + " " + takeNamed(m["k"])
}

fun varargs(vararg ns: Named?): String = ns.joinToString(" ") { takeNamed(it) }

fun spread(l: Label?): String {
    val arr = arrayOf<Label?>(l, Label("s"))
    return varargs(*arr)
}

fun others(i: Ids?, c: Color?): String {
    val n: Named? = i
    val m: Named? = c
    val xs = mutableListOf<Named?>()
    xs.add(i)
    xs.add(c)
    return takeNamed(n) + " " + takeNamed(m) + " " + (m == Color.GREEN) + " " + (xs[1] == Color.GREEN) + " " + takeNamed(xs[0]) + " " + takeNamed(xs[1]) + " " + varargs(i, c)
}

fun main() {
    for (l in listOf<Label?>(null, Label("a"))) {
        val n: Named? = l
        println(takeNamed(n) + " " + (n is Label) + " " + (n == null) + " " + n?.name())
        println(takeNamed(l) + " " + cast(l) + " " + takeNamed(result(l)) + " " + takeNamed(branch(l, true)))
        println(lam(l) + " " + adapted(l) + " " + paired(Pair(l, 1)) + " " + prop(l) + " " + reassigned(l))
        println(listOps(l) + " " + back(l))
        println(mapOps(l))
        println(literals(l))
        println(varargs(l, null) + " | " + spread(l))
    }
    println(others(null, null))
    println(others(Ids(listOf(1, 2)), Color.GREEN))
}
