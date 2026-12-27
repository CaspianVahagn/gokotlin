// P-706: an exception that narrows `message` to a `String`, or `cause` to a narrower type: the Go methods keep the types of `rt.Throwable`
class Bad(val code: Int) : Exception() {
    override val message: String get() = "code $code"
}

class Valued : Exception() {
    override val message: String = "valued"
}

class Given(override val message: String) : Exception(message)

open class Plain(override val message: String) : RuntimeException()

class Below : Plain("below")

class Changing(override var message: String) : Exception()

class Caused(override val cause: IllegalStateException) : Exception("caused")

class Inner : RuntimeException("inner")

class Wrapped(override val cause: Inner) : Exception("wrapped")

class Maybe(override val cause: Inner?) : Exception("maybe")

class Rooted(override val cause: Throwable) : Exception("rooted")

sealed class Shape : Exception() {
    abstract override val message: String
}

class Round(val r: Int) : Shape() {
    override val message: String get() = "round $r"
}

object Flat : Shape() {
    override val message = "flat"
}

open class Level : Exception("root") {
    override val message: String? get() = "level"
}

open class Narrow : Level() {
    override val message: String get() = "narrow"
}

class Deeper : Narrow() {
    override val message: String get() = "deeper than " + super.message
}

abstract class Coded(val code: Int) : Exception() {
    override val message: String get() = "coded $code"
    fun describe(): String = "[" + message.uppercase() + "]"
}

class Seven : Coded(7)

fun show(label: String, t: Throwable) = println("$label ${t.message} $t ${t.cause?.message}")

fun size(s: String) = s.length

fun main() {
    try {
        throw Bad(3)
    } catch (e: Exception) {
        println(e.message)
        println(e.message?.length)
    }
    println(Bad(4).message.length)
    val bad = Bad(5)
    println(bad.message + "!")
    println(size(bad.message))
    println("$bad ${bad.message}")
    println(bad)
    println(bad.toString())
    show("bad", bad)
    val v = Valued()
    println(v.message.length)
    show("valued", v)
    show("given", Given("hi"))
    println(Given("four").message.length)
    show("plain", Plain("p"))
    show("below", Below())
    println(Below().message.length)
    val ch = Changing("one")
    val before: Throwable = ch
    val first = before.message
    ch.message = "two"
    println("$first ${before.message} ${ch.message.length}")
    val c = Caused(IllegalStateException("state"))
    println(c.cause.message)
    show("caused", c)
    val w = Wrapped(Inner())
    println(w.cause.message)
    val inner: Inner = w.cause
    println(inner)
    show("wrapped", w)
    println(Maybe(null).cause)
    println(Maybe(Inner()).cause?.message)
    show("none", Maybe(null))
    show("some", Maybe(Inner()))
    println(Rooted(Inner()).cause.message)
    show("rooted", Rooted(Inner()))
    val shapes: List<Shape> = listOf(Round(2), Flat)
    for (s in shapes) {
        println(s.message.length)
        println(
            when (s) {
                is Round -> "r " + s.message
                Flat -> "f " + s.message
            },
        )
        show("shape", s)
    }
    val narrow: Narrow = Deeper()
    val level: Level = narrow
    println(narrow.message.length)
    println(level.message)
    show("deeper", level)
    show("narrow", Narrow())
    show("level", Level())
    println(Seven().describe())
    show("seven", Seven())
    val anon = object : Exception() {
        override val message: String = "anonymous"
    }
    println(anon.message.length)
    println(anon.message)
    val thrown: Throwable = anon
    println(thrown.message)
    val read = Bad::message
    println(read(Bad(8)).length)
    println(listOf(Bad(1), Bad(2)).map { it.message })
    println(listOf(Bad(1), Bad(2)).map(Bad::message))
    val bound = Bad(9)::message
    println(bound().length)
    val maybe: Bad? = if (first == null) null else Bad(10)
    println(maybe?.message?.length)
    with(Bad(11)) { println(message.length) }
    edges()
}

data class Data(override val message: String, val code: Int) : Exception()

class Lazy1 : Exception() {
    override val message: String by lazy { println("computed"); "lazy" }
}

class Gone : Exception() {
    override val message: String get() = error("no message")
}

class Never : Exception("x") {
    override val cause: Nothing? = null
}

class OfKind(override val cause: Exception) : Exception("kind")

class Opt(override val cause: IllegalStateException? = null) : Exception("opt")

class Built(n: Int) : Exception() {
    override val message: String
    override val cause: RuntimeException

    init {
        message = "body $n"
        cause = IllegalArgumentException("arg")
    }
}

interface Numbered {
    val code: Int
}

class Both(override val message: String, override val code: Int) : Exception(), Numbered

open class Tagged(open val tag: String) : Exception() {
    override val message: String
        get() = "tag $tag"
}

class Sub : Tagged("s")

fun fail(n: Int): Int {
    if (n > 0) throw Data("data $n", n)
    return n
}

fun edges() {
    println(Data("d", 1))
    println(Data("d", 1) == Data("d", 1))
    val (m, c) = Data("e", 2)
    println("$m $c ${m.length}")
    println(Data("d", 1).copy(message = "f").message.length)
    val l = Lazy1()
    println(l.message.length)
    println(l)
    println(Never().cause)
    println(Never())
    println(OfKind(IllegalStateException("k")).cause.message)
    println(Opt().cause)
    println(Opt(IllegalStateException("o")).cause?.message)
    val b = Built(3)
    println("${b.message.length} ${b.cause.message} $b")
    println(Both("both", 4).message + Both("both", 4).code)
    println(Sub().message.length)
    println(Sub())
    val r = runCatching { fail(1) }
    println(r.exceptionOrNull()?.message)
    try {
        fail(2)
    } catch (e: Data) {
        println(e.message.length + e.code)
    }
    try {
        throw OfKind(RuntimeException("r"))
    } catch (e: Exception) {
        println(e.cause?.message)
        println(e)
    }
}
