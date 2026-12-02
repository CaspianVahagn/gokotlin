interface Named {
    fun name(): String
}

interface Sized {
    fun size(): Int
}

class Item(val n: String, val s: Int) : Named, Sized {
    override fun name() = n
    override fun size() = s
}

fun <T> describeBoth(x: T): String where T : Named, T : Sized = x.name() + ":" + x.size()

class Cell<T : Named>(val item: T) {
    fun label(): String = item.name()
}

class Wrap<T>(val v: T) {
    companion object {
        fun <U> of(x: U): Wrap<U> = Wrap(x)
    }

    fun <T> twice(x: T): List<T> = listOf(x, x)

    fun <R> then(f: (T) -> R): R = f(v)
}

fun <T> Wrap<T>.dup(): List<T> = listOf(v, v)

fun <T> List<T>.second(): T = this[1]

interface Transformer<A, B> {
    fun apply(a: A): B
    fun twice(a: A, f: (B) -> A): A = f(apply(a))
}

class Len : Transformer<String, Int> {
    override fun apply(a: String): Int = a.length
}

class Chain<A>(val first: Transformer<A, A>) : Transformer<A, A> {
    override fun apply(a: A): A = first.apply(first.apply(a))
}

class Upper : Transformer<String, String> {
    override fun apply(a: String): String = a + "!"
}

fun <T> cast(x: Any?): T = x as T

fun <T> asInt(x: T): Int? = if (x is Int) x else null

fun <T> firstNonNull(a: T?, b: T?): T? = if (a != null) a else b

fun <T> countMatches(xs: List<T>, p: (T) -> Boolean): Int {
    var n = 0
    for (x in xs) if (p(x)) n += 1
    return n
}

fun <T> fill(n: Int, x: T): List<T> {
    val out = mutableListOf<T>()
    for (i in 0 until n) out.add(x)
    return out
}

fun <T, R> mapAll(xs: List<T>, f: (T) -> R): List<R> {
    val out = mutableListOf<R>()
    for (x in xs) out.add(f(x))
    return out
}

fun main() {
    val it = Item("pen", 3)
    println(describeBoth(it))
    println(Cell(it).label())

    val w = Wrap(10)
    println(w.then { it + 1 })
    println(w.then { "v" + it })
    println(w.twice("a").size)
    println(Wrap.of("x").v)
    println(w.dup().size)
    println(listOf("a", "b", "c").second())

    val len = Len()
    println(len.apply("four"))
    println(len.twice("abc") { "n" + it })
    val ch = Chain(Upper())
    println(ch.apply("hey"))
    println(ch.twice("hi") { it + "?" })

    println(cast<String>("typed"))
    println(asInt(5))
    println(asInt("s"))
    println(firstNonNull<String?>(null, "b"))
    println(firstNonNull<Item?>(null, null) == null)
    println(countMatches(listOf(1, 2, 3, 4)) { it % 2 == 0 })
    println(fill(2, "z").size)
    println(mapAll(listOf(1, 2, 3)) { it * it }.joinToString("-"))
}
