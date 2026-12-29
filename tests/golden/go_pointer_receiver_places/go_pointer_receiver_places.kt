// P-816: a method with a pointer receiver of a defined Go type (`scanner.ErrorList.Add`, `slog.Level.UnmarshalText`) and `add` of a Go slice type change the variable or property that the receiver was
// read from: after a smart cast, `!!` and `?.`, and inside `with`, `apply`, `run`, `let` and an inline function of the program.
import go.go.scanner.ErrorList
import go.go.token.Position
import go.log.slog.Level
import go.log.slog.LevelInfo
import go.net.Buffers
import go.sort.StringSlice

class Inner { val names = StringSlice(); var more: StringSlice? = null }

class Holder {
    val list = ErrorList()
    val names = StringSlice()
    var others = StringSlice()
    var level = LevelInfo
    var maybe: ErrorList? = null
    val fixed: StringSlice? = StringSlice()
    var inner: Inner? = Inner()
    var log = ""

    fun self(): Holder { log += "self "; return this }
    fun word(s: String): String { log += "$s "; return s }
    fun fill() {
        with(others) { add("a"); add(word("b")) }
        others.apply { add(word("c")); add("d") }
    }
}

object Registry { val names = StringSlice(); var last: StringSlice? = StringSlice() }

abstract class Base { protected val own = StringSlice(); fun fill() { with(own) { add("a"); add("b") }; own.add("c") }; fun text() = own.toList() }
class Derived : Base()
class Pair2<T>(val first: T, var second: T)

val top = StringSlice()
var topMaybe: ErrorList? = ErrorList()
val topPopped = fresh().let { it.add("t"); it.size }

fun fresh(): StringSlice = StringSlice(listOf("f"))
fun fail(): String = throw IllegalStateException("no")
inline fun StringSlice.twice(s: String) { add(s); add(s) }
inline fun maybeAdd(a: StringSlice?, b: StringSlice) { a?.add("a"); b.add("b") }
inline fun build(f: StringSlice.() -> Unit): StringSlice { val s = StringSlice(); s.f(); return s }

fun smartCasts() {
    var n: ErrorList? = ErrorList()
    if (n != null) n.add(Position(), "x")
    println(n!!.len())
    n!!.add(Position(), "y")
    n?.add(Position(), "z")
    println(n.len())
    var s: StringSlice? = StringSlice()
    if (s == null) return
    s.add("a"); s!!.add("b"); s?.add("c")
    println(s.toList())
    val v: StringSlice? = StringSlice()
    v?.add("a"); v!!.add("b")
    while (v.size < 4) v.add("w")
    println(v.toList())
    var l: Level? = LevelInfo
    l!!.unmarshalText("ERROR".encodeToByteArray())
    println(l.string())
    var b: Buffers? = Buffers()
    b?.add("raw".encodeToByteArray()); b?.add(s[0].encodeToByteArray())
    println(b!!.toList().map { it.decodeToString() })
}

fun properties() {
    val h = Holder()
    with(h.list) { add(Position(), "a"); add(Position(), "b") }
    h.list.apply { add(Position(), "a"); add(Position(), "b") }
    println(h.list.len())
    with(h.names) { add("1"); add("2") }
    h.names.apply { add("3"); add("4") }
    h.names.run { add("5"); add("6") }
    h.names.let { it.add("7"); it.add("8") }
    h.names.also { it.add("9") }.add("10")
    println(h.names.toList())
    h.fill()
    println("${h.others.toList()} ${h.log}")
    with(h.level) { unmarshalText("WARN".encodeToByteArray()); println(string()) }
    println(h.level.string())
    h.maybe?.add(Position(), "none")
    h.maybe = ErrorList()
    h.maybe?.add(Position(), "a"); h.maybe!!.add(Position(), "b"); h.maybe?.let { it.add(Position(), "c"); it.add(Position(), "d") }
    println(h.maybe?.len())
    h.fixed?.add("a"); if (h.fixed != null) h.fixed.add("b"); h.fixed?.apply { add("c"); add("d") }
    println(h.fixed?.toList())
    h.inner!!.names.add("a"); h.inner?.names?.add("b"); with(h.inner!!.names) { add("c"); add("d") }
    println(h.inner?.names?.toList())
    h.log = ""
    with(h.self().names) { add("11"); add("12") }
    h.self().names.takeIf { it.size > 0 }?.let { it.add("13"); it.add("14") }
    println("${h.names.size} ${h.log}")
    with(h) { with(names) { add("n1"); with(others) { add("n2"); add("n3") }; add("n4") } }
    println("${h.names.size} ${h.others.size}")
    with(Registry.names) { add("a"); add("b") }
    Registry.last?.add("c"); Registry.last!!.add("d")
    println("${Registry.names.toList()} ${Registry.last?.toList()}")
    with(top) { add("a"); add("b") }
    topMaybe!!.add(Position(), "a"); topMaybe?.let { it.add(Position(), "b"); it.add(Position(), "c") }
    println("${top.toList()} ${topMaybe?.len()} $topPopped")
}

fun others() {
    val d = Derived()
    d.fill()
    println(d.text())
    val p = Pair2(StringSlice(), StringSlice())
    p.first.add("a"); with(p.second) { add("b"); add("c") }
    println("${p.first.toList()} ${p.second.toList()}")
    // a collection of nullable values holds the boxes
    val m = mutableMapOf<String, StringSlice?>("k" to StringSlice())
    m["k"]?.add("a"); m["k"]!!.add("b")
    val l = listOf<StringSlice?>(StringSlice(), null)
    l[0]?.add("a"); for (x in l) x?.add("b")
    println("${m["k"]?.toList()} ${l[0]?.toList()}")
}

fun locals() {
    var x = StringSlice()
    x.apply { add("1"); add("2") }
    x.let { it.add("3"); it.add("4") }
    x.twice("t")
    maybeAdd(x, x)
    maybeAdd(null, x)
    println(x.toList())
    println(build { add("b1"); add("b2") }.toList())
    val fs = with(x) { listOf({ add("f1") }, { add("f2") }) }
    fs.forEach { it() }
    println(x.size)
}

// what is evaluated, and when, is Kotlin's: the receiver and its null check before the argument
fun order() {
    val h = Holder()
    var n: StringSlice? = null
    try { n!!.add(h.word("argument")) } catch (e: NullPointerException) { println("null '${h.log}'") }
    n?.add(h.word("argument"))
    println("'${h.log}'")
    n = StringSlice()
    n.add(try { fail() } catch (e: IllegalStateException) { "caught" })
    println(n.toList())
    val replace = { n = StringSlice(); "s" }
    n!!.add(replace())
    println(n!!.size)
    n!!.add(if (n!!.size == 0) replace() else "x")
    println(n!!.size)
    n!!.add(n!!.let { it.add("inside"); "outside" })
    println(n!!.toList())
    val o = object { fun go() { n?.add("o1"); n!!.add("o2") } }
    o.go()
    println(n?.size)
}

fun main() {
    smartCasts()
    properties()
    others()
    locals()
    order()
}
