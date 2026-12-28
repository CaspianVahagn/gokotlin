// P-784: an `Array<() -> Unit>` where the declaration has functions that return a type parameter is a Go `[]func() struct{}`: read, passed on element by element, copied, spread to a member of the same kind,
// and made as one where it goes to such a declaration (`arrayOf({ .. })` in an argument, a result, a default value).
interface Def<T> { fun all(vararg fs: () -> T); fun arr(fs: Array<() -> T>); fun opt(vararg fs: (() -> T)?); fun num(vararg fs: (Int) -> T) }
fun <T> functions(f: () -> T): Array<() -> T> = arrayOf(f)
fun <T> first(xs: Array<out T>): T = xs[0]
fun <T> calls(vararg fs: () -> T): Int { for (f in fs) f(); return fs.size }
fun runIt(f: () -> Unit) = f()
fun runOpt(f: (() -> Unit)?) { if (f == null) println("none") else f() }
fun runNum(f: (Int) -> Unit) = f(8)
fun runAll(vararg fs: () -> Unit) { for (f in fs) f() }
fun runArray(fs: Array<out () -> Unit>) { for (f in fs) f() }

class Reads : Def<Unit> {
    override fun all(vararg fs: () -> Unit) {
        for (f in fs) f()
        fs.forEach { it() }
        println("${fs.size} ${fs.lastIndex} ${fs.isEmpty()} ${fs.count { it(); true }}")
        fs.first()()
        fs[fs.size - 1]()
        val a = fs
        for ((i, f) in a.withIndex()) { println(i); f() }
        println(a === fs)
        val f = fs[0]
        f()
        println(fs.map { it() }.size)
        fs.asSequence().forEach { it() }
        println(calls(*fs))
        first(fs)()
        val n: Array<out () -> Unit>? = fs
        if (n != null) println(n.size)
    }
    override fun arr(fs: Array<() -> Unit>) { fs[0] = { println("new") }; val t = fs[0]; t(); for (f in fs) f() }
    override fun opt(vararg fs: (() -> Unit)?) { for (f in fs) f?.invoke(); fs.forEach { println(it == null) }; println(fs.filterNotNull().size) }
    override fun num(vararg fs: (Int) -> Unit) { for (f in fs) f(1); fs.first()(2) }
}

class Passes : Def<Unit> {
    override fun all(vararg fs: () -> Unit) {
        for (f in fs) runIt(f)
        fs.forEach { runIt(it) }
        runIt(fs[0])
        val f = fs[0]
        f()
        runIt(f)
        runIt(if (fs.size > 1) fs[1] else { { println("one") } })
        val g = when (fs.size) { 0 -> null; 1 -> fs[0]; else -> fs[1] }
        if (g != null) runIt(g)
        val l = mutableListOf(fs[0])
        for (x in fs) l.add(x)
        l.addAll(fs)
        l.forEach { it() }
        fs.filter { true }.forEach { it() }
        for (x in fs.copyOf()) runIt(x)
        runAll(*fs.map<() -> Unit, () -> Unit> { it }.toTypedArray())
        runArray(fs.map<() -> Unit, () -> Unit> { it }.toTypedArray())
        Reads().num({ println("num $it") })
    }
    override fun arr(fs: Array<() -> Unit>) { val h = { println("h") }; fs[0] = h; runIt(fs[0]) }
    override fun opt(vararg fs: (() -> Unit)?) { for (f in fs) if (f != null) runIt(f); fs.forEach { runOpt(it) }; runOpt(fs[1]); runOpt(fs.lastOrNull()); val o = fs[1]; runOpt(o) }
    override fun num(vararg fs: (Int) -> Unit) { for (f in fs) runNum(f) }
}

open class Box<T>(val fs: Array<() -> T>, var g: Array<() -> T>)
data class Data<T>(val fs: Array<() -> T>, val n: Int)
abstract class Base<T> : Def<T> { override fun all(vararg fs: () -> T) { println("base ${fs.size}"); for (f in fs) f() } }
class Derived : Base<Unit>() {
    override fun all(vararg fs: () -> Unit) { super.all(*fs); super.all({ println("mixed") }, *fs) }
    override fun arr(fs: Array<() -> Unit>) = all(*fs)
    override fun opt(vararg fs: (() -> Unit)?) {}
    override fun num(vararg fs: (Int) -> Unit) = println(fs.size)
}

interface Hooks<T> { fun named(fs: Array<(String) -> T>); fun make(n: Int): Array<() -> T>; fun nulls(fs: Array<(() -> T)?>); val field: Array<() -> T> }
class Log : Hooks<Unit> {
    override fun named(fs: Array<(String) -> Unit>) { fs.forEach { it("n") }; fs[0] = { s -> println("new $s") }; fs[0]("x") }
    override fun make(n: Int): Array<() -> Unit> = if (n == 1) arrayOf({ println("made") }) else Array(n) { i -> { println("made $i") } }
    override fun nulls(fs: Array<(() -> Unit)?>) { for (f in fs) if (f == null) println("null") else f() }
    override val field: Array<() -> Unit> = arrayOf({ println("field") })
}
class Fixed : Box<Unit>(arrayOf({ println("super") }), arrayOf({ println("super g") }))
fun <T> each(fs: Array<() -> T>) { for (f in fs) f() }
fun <T> eachOr(f: () -> T, fs: Array<() -> T> = arrayOf(f)) = each(fs)
fun top() = println("top")

/** Arrays that are made where they are given to a declaration with a `() -> T`. */
fun made(n: Int) {
    val h = { println("held") }
    Log().named(arrayOf({ s -> println("p $s") }, { s -> println("q $s") }))
    val i: Hooks<Unit> = Log()
    i.named(arrayOf({ s -> println("i $s") }))
    for (f in Log().make(1)) f()
    i.make(2).forEach { it() }
    Log().nulls(arrayOf({ println("one") }, null))
    Log().nulls(arrayOfNulls(2))
    Log().field[0]()
    each(arrayOf({ println("each") }, h, ::top))
    each(Array(2) { k -> { println("k$k") } })
    each(if (n > 1) arrayOf({ println("many") }) else arrayOf(h))
    eachOr(h)
    eachOr(h, arrayOf({ println("given") }))
    println(calls(*arrayOf({ println("spread") }), { println("last") }))
    val b = Box(arrayOf({ println("fs") }), arrayOf(h))
    b.fs[0] = { println("set") }
    b.g = arrayOf({ println("g") })
    each(b.fs)
    each(b.g)
    each(Fixed().fs)
}

fun main() {
    val d: List<Def<Unit>> = listOf(Reads(), Passes(), Derived())
    for (x in d) {
        println("--")
        x.all({ println("a") }, { println("b") })
        x.arr(functions { println("c") })
        x.opt({ println("d") }, null)
        x.num({ println("e $it") }, { println("f $it") })
    }
    val b = Box(functions { println("box") }, functions { println("var") })
    for (f in b.fs) f()
    b.fs.forEach { runIt(it) }
    b.g[0]()
    b.g = b.fs
    b.g[0]()
    val (fs, n) = Data(b.fs, 3)
    fs[0]()
    println(n)
    made(2)
}
