// P-744: a `Result` that exists already goes where a wider `Result` is expected (`Result<out T>`), and the smart cast after an assignment reads the narrower one.
interface Shape { fun area(): Int }

class Sq(val s: Int) : Shape {
    override fun area() = s * s
    override fun toString() = "Sq($s)"
}

@JvmInline value class Label(val text: String)

enum class Color { RED }

fun take(r: Result<Int?>) = println(r.getOrNull())

fun any(r: Result<Any?>) = println("$r ${r.getOrNull()} ${r.isSuccess}")

fun anyOrNull(r: Result<Any?>?) = println(r)

fun shape(r: Result<Shape>) = println("$r ${r.getOrThrow().area()}")

fun number(r: Result<Number>) = println("$r ${r.getOrThrow().toInt()}")

fun <T> generic(r: Result<T>): Result<Any?> = r

fun <T> both(a: Result<T>, b: Result<T>) = println("$a $b")

fun Result<Any?>.show() = println("receiver $this")

class Holder(var r: Result<Any?>) {
    val wide: Result<Any?> get() = r
}

fun widened(a: Result<Int>): Result<Any> = a

fun default(a: Result<Int>, b: Result<Any?> = a) = println(b)

fun map(m: Map<String, Result<Int?>>) = println(m)

fun pair(p: Pair<String, Result<Any?>>) = println(p)

fun list(xs: List<Result<Any?>>) = println(xs)

fun function(f: () -> Result<Any?>) = println(f())

fun consumer(f: (Result<Int>) -> Unit) = f(Result.success(9))

fun print(r: Result<Any?>) = println(r)

fun get(): Result<Int> = Result.success(11)

inline fun inlined(r: Result<Any?>) = println(r)

fun values() {
    val a = Result.success(1)
    take(a)
    any(a)
    any(runCatching { 2 })
    println(generic(a))
    both(a, Result.success("x"))
    a.show()
    val h = Holder(a)
    println(h.wide)
    h.r = runCatching { "s" }
    println(h.r)
    var v: Result<Any?> = Result.success(null)
    println(v)
    v = a
    println(v)
    println(v == a)
    println(v.hashCode() == a.hashCode())
    println(widened(a))
    default(a)
    inlined(a)
    val failure: Result<Int> = Result.failure(IllegalStateException("no"))
    any(failure)
    val none: Result<Int>? = null
    anyOrNull(none)
    val some: Result<Int>? = a
    anyOrNull(some)
    println(none ?: Result.success("none"))
}

fun kinds() {
    val sq = Result.success(Sq(3))
    shape(sq)
    any(sq)
    number(Result.success(2.5))
    val boxed: Result<Int?> = Result.success(4)
    any(boxed)
    val empty: Result<Int?> = Result.success(null)
    any(empty)
    val label = Result.success(Label("l"))
    any(label)
    val nullableLabel: Result<Label?> = label
    any(nullableLabel)
    any(Result.success(Color.RED))
    any(runCatching { println("run") })
    val xs = Result.success(listOf<Int>())
    any(xs)
    val noList: Result<List<Int>?> = Result.success(null)
    any(noList)
    val wide: Result<Any?> = xs
    println(wide == xs)
    println(wide.hashCode() == xs.hashCode())
}

fun collections() {
    val a = Result.success(1)
    map(mapOf("a" to Result.success(null)))
    map(mapOf("b" to a))
    val p = "k" to a
    pair(p)
    pair("z" to a)
    val xs = listOf(a, Result.success(2))
    list(xs)
    list(listOf(a, Result.success("x")))
    val ml = mutableListOf<Result<Any?>>()
    ml.add(a)
    ml += a
    println(ml)
    val m = mutableMapOf<String, Result<Any?>>()
    m["a"] = a
    println(m)
    val t: Triple<Any, Result<Any?>, Result<Any?>> = Triple(1, a, Result.success("t"))
    println(t)
    println(listOf<Result<Any?>>(get()).contains(get()))
}

fun functions() {
    val a = Result.success(1)
    val g: () -> Result<Int> = { a }
    function(g)
    function(::get)
    function { get() }
    consumer(::print)
    val h: (Result<Any?>) -> Unit = { println(it) }
    consumer(h)
    val w: Result<Any?> = if (get().isSuccess) a else Result.success("q")
    println(w)
}

fun smartCasts() {
    var v: Result<Number?> = Result.success(null)
    println(v)
    v = Result.success(2.5)
    println(v.getOrThrow())
    println(v.isSuccess)
    number(v)
    var w: Result<Any?> = Result.success(1)
    w = Result.success("abc")
    println(w.getOrThrow().length)
    var u: Result<Int?> = Result.success(null)
    u = Result.success(3)
    println(u.getOrThrow() + 1)
    println(u.map { it + 2 })
    var s: Result<Shape> = Result.success(Sq(1))
    s = Result.success(Sq(5))
    println(s.getOrThrow().s)
    var n: Result<Int>? = null
    n = get()
    any(n)
    println(n.getOrThrow() + 1)
}

interface Src { fun load(k: Int): Result<Number?> }

class Local : Src {
    override fun load(k: Int): Result<Number?> { val r = runCatching { neg(k) }; return r }
}

class Cell(var any: Result<Any?>) { var number: Result<Int?> = Result.success(null) }

fun neg(k: Int): Int = if (k < 0) error("neg") else k

fun brief(r: Result<Any?>) = println("${r.getOrNull()} ${r.exceptionOrNull()?.message}")

fun local(k: Int): Result<Any?> { val r = runCatching { neg(k) }; return r }

fun direct(k: Int): Result<Int?> { return runCatching { neg(k) } }

fun body(k: Int): Result<Any?> = runCatching { neg(k) }

fun <T : Any> genericLocal(t: T): Result<Any?> { val r = runCatching { t }; return r }

fun branch(k: Int): Result<Any?> = if (k > 0) runCatching { neg(k) } else runCatching { "x" }

fun choice(k: Int): Result<Any?> = when { k > 0 -> runCatching { neg(k) }; else -> Result.failure(IllegalStateException("w")) }

fun tried(k: Int): Result<Any?> { val r = try { runCatching { neg(k) } } catch (e: Exception) { Result.success(0) }; return r }

fun mapped(k: Int): Result<Number?> { val r = runCatching { neg(k) }.map { it * 2 }; return r }

fun mapCaught(k: Int): Result<Int?> { val r = runCatching { neg(k) }.mapCatching { it * 2 }; return r }

fun recovered(k: Int): Result<Any?> = runCatching { neg(k) }.recover { "rec" }

fun never(k: Int): Result<Any?> { val r = runCatching { error("always $k") }; return r }

fun nullable(k: Int): Result<Number?> { val r = runCatching { if (k > 0) k else null }; return r }

// the same for any `val r = try ..; return r` of a narrower type: the catch sets the named result of the function's type
fun boxedTry(k: Int): Int? { val r = try { neg(k) } catch (e: Exception) { -1 }; return r }

fun listTry(k: Int): List<Any> { val r = try { listOf(neg(k)) } catch (e: Exception) { listOf(-1) }; return r }

fun inlined() {
    for (k in listOf(3, -3)) {
        brief(Local().load(k))
        brief(local(k))
        brief(direct(k))
        brief(body(k))
        brief(runCatching { neg(k) })
        take(runCatching { neg(k) })
        var v: Result<Any?> = Result.success(null)
        v = runCatching { neg(k) }
        brief(v)
        val cell = Cell(runCatching { neg(k) })
        cell.number = runCatching { neg(k) }
        brief(cell.any)
        brief(cell.number)
        val lambda: () -> Result<Any?> = { val r = runCatching { neg(k) }; r }
        brief(lambda())
        brief(genericLocal(k))
        brief(branch(k))
        brief(choice(k))
        brief(tried(k))
        brief(mapped(k))
        brief(mapCaught(k))
        brief(recovered(k))
        brief(nullable(k))
        println(boxedTry(k))
        println(listTry(k))
    }
    brief(never(1))
}

fun main() {
    values()
    kinds()
    collections()
    functions()
    smartCasts()
    inlined()
}
