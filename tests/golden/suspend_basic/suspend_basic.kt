import kotlinx.coroutines.runBlocking

// suspend functions are Go functions with the context first (ADR-0029, P-27); `ctx` is reserved inside them

suspend fun twice(a: Int): Int = a * 2

suspend fun sumTwice(a: Int, b: Int): Int {
    val x = twice(a)
    val y = twice(b)
    return x + y
}

// a user parameter named ctx is renamed
suspend fun withCtx(ctx: Int): Int = twice(ctx) + 1

// a local or a lambda parameter called ctx (or context, the Go package) is renamed as well
suspend fun shadow(): Int {
    val ctx = 3
    val context = 4
    return applyTo(ctx) { ctx -> ctx + context }
}

// never uses its context: the parameter stays unused (Go allows that)
suspend fun constant(): String = "constant"

suspend fun applyTo(n: Int, f: suspend (Int) -> Int): Int = f(n)

suspend fun twiceOf(n: Int, f: suspend (Int, Int) -> Int): Int = f(n, n)

// a suspend inline function is inlined into its caller together with the suspend lambda
suspend inline fun <T> measured(label: String, block: suspend () -> T): T {
    println("start $label")
    val result = block()
    println("end $label")
    return result
}

interface Source {
    suspend fun next(): Int
    suspend fun label(): String = "source"
}

class Counter(private var n: Int) : Source {
    override suspend fun next(): Int {
        n += twice(1)
        return n
    }

    suspend fun reset(to: Int) {
        n = to
    }
}

class Fixed : Source {
    override suspend fun next(): Int = 7
    override suspend fun label(): String = "fixed"
}

suspend fun drain(s: Source, count: Int): List<Int> {
    val out = mutableListOf<Int>()
    for (i in 0 until count) out.add(s.next())
    return out
}

// a suspend lambda has a ctx parameter of its own and may call suspend functions
suspend fun nested(): Int {
    val inner: suspend (Int) -> Int = { v -> twice(v) + sumTwice(v, v) }
    return applyTo(5, inner)
}

suspend fun greet(name: String = "you", times: Int = 1): String = "hi $name".repeat(times) + twice(times)

suspend fun <T> identity(x: T): T = x

suspend fun Int.plusTwice(other: Int): Int = this + twice(other)

interface Repo<T> {
    suspend fun load(id: Int): T
}

class Names : Repo<String> {
    override suspend fun load(id: Int): String = "n${twice(id)}"
}

abstract class Base {
    abstract suspend fun step(): Int
    open suspend fun twiceStep(): Int = step() * 2
}

class Impl : Base() {
    override suspend fun step(): Int = twice(3)
}

class Html {
    val parts = mutableListOf<String>()
    fun add(s: String) {
        parts.add(s)
    }
}

// a suspend lambda with a receiver: the receiver follows the context
suspend fun html(build: suspend Html.() -> Unit): Html {
    val h = Html()
    h.build()
    return h
}

class Box<T>(val v: T) {
    suspend fun get(): T = v
    suspend fun <R> map(f: suspend (T) -> R): R = f(v)
}

suspend fun maybe(f: (suspend () -> Int)?): Int = f?.invoke() ?: -1

fun main() = runBlocking {
    println(twice(4))
    println(sumTwice(1, 2))
    println(withCtx(10))
    println(constant())
    println(shadow())
    println(applyTo(3) { twice(it) + 1 })
    println(twiceOf(6) { a, b -> a + b })
    println(measured("block") { sumTwice(2, 3) })
    val counter = Counter(0)
    println(drain(counter, 3))
    counter.reset(100)
    println(counter.next())
    println(counter.label())
    val sources: List<Source> = listOf(counter, Fixed())
    for (s in sources) println("${s.label()} ${s.next()}")
    println(nested())
    val result = runBlocking { twice(21) }
    println(result)
    println(greet())
    println(greet("x", 2))
    println(identity("id"))
    println(4.plusTwice(5))
    val repo: Repo<String> = Names()
    println(repo.load(2))
    println(Impl().twiceStep())
    val h = html {
        add("a")
        add(twice(2).toString())
    }
    println(h.parts)
    val box = Box(5)
    println(box.get())
    println(box.map { it + twice(1) })
    println(maybe { 3 })
    println(maybe(null))
    val local: suspend (Int) -> Int = { twice(it) }
    println(local(8))
    suspend fun localFn(x: Int): Int = twice(x) + 1
    println(localFn(1))
    val scoped = runBlocking<Int> { twice(1) }
    println(scoped)
}
