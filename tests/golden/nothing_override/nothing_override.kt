// P-724: a member of the result type Nothing that overrides one with a result is declared with that result in Go
import go.io.Writer

interface Source {
    fun get(): Int
    val size: Int
}

interface Failing : Source {
    override fun get(): Nothing
}

class Empty : Failing {
    override fun get(): Nothing = error("no get")
    override val size: Nothing get() = error("no size")
}

open class Base {
    open fun make(): String = "base"
}

open class Bad : Base() {
    override fun make(): Nothing = error("no make")
}

class Worse : Bad()

interface Gen<T> {
    fun pull(): T
}

class IntGen : Gen<Int> {
    override fun pull(): Nothing = error("no int")
}

class UnitGen : Gen<Unit> {
    override fun pull(): Nothing = error("no unit")
}

class NothingGen : Gen<Nothing> {
    override fun pull(): Nothing = error("no nothing")
}

class AnyGen<T> : Gen<T> {
    override fun pull(): Nothing = error("no t")
}

class NoIterator : Iterable<Int> {
    override fun iterator(): Nothing = error("no iterator")
}

class Sink : Writer {
    override fun write(p: ByteArray): Nothing = error("no write")
}

fun message(block: () -> Unit) = println(runCatching(block).exceptionOrNull()?.message)

fun use(s: Source) {
    message { s.get() }
    message { val n = s.size; println(n) }
}

fun base(b: Base) = message { val s = b.make(); println(s) }

fun gen(g: Gen<Int>) = message { g.pull() }

fun unit(g: Gen<Unit>) = message { g.pull() }

fun iterate(i: Iterator<Int>) {
    println(i.hasNext())
    message { i.next() }
}

fun all(xs: Iterable<Int>) = message { for (x in xs) println(x) }

fun direct(w: Worse): String = w.make()

fun write(w: Writer) = message { w.write(ByteArray(1)) }

fun main() {
    use(Empty())
    base(Bad())
    base(Worse())
    message { direct(Worse()) }
    gen(IntGen())
    unit(UnitGen())
    gen(AnyGen<Int>())
    message { NothingGen().pull() }
    iterate(object : Iterator<Int> {
        override fun hasNext() = false
        override fun next(): Nothing = throw NoSuchElementException("end")
    })
    val empty = object : Iterable<Int> {
        override fun iterator() = object : Iterator<Nothing> {
            override fun hasNext() = false
            override fun next(): Nothing = throw NoSuchElementException()
        }
    }
    all(empty)
    println(empty.toList())
    all(NoIterator())
    val order = object : Comparator<Int> {
        override fun compare(a: Int, b: Int): Nothing = error("no order")
    }
    message { listOf(2, 1).sortedWith(order) }
    write(Sink())
}
