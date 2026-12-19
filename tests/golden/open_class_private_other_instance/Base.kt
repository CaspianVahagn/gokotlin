package base

// P-387 (Q888): a private property of an open class read and written through another instance (`other.n`). An open class is a Go interface
// and a struct (ADR-0002); the interface gets the unexported method `counterBase()` that returns the struct, so `other.counterBase().n` reaches
// the field of any instance: a subclass of this package or of another one (it embeds the struct, the method is promoted).
open class Counter(start: Int) {
    private var n = start
    private val label = "c$start"

    // a fixed-size table (P-380): a Go array field, `other.counterBase().bt[i]`
    private val bt = IntArray(4)

    // through `this`: the field itself, as before
    fun bump() {
        n += 1
        bt[0] += 1
    }

    // read
    fun sum(other: Counter): Int = other.n + n

    // write
    fun take(other: Counter) {
        n = other.n
        other.n = 0
    }

    // compound assignment, increment, the table
    fun absorb(other: Counter) {
        other.n += 10
        other.n++
        n += other.n
        other.bt[other.n and 3] += 2
        bt[1] = other.bt[0] + other.bt[other.n and 3]
    }

    // the table as a whole (the slice over the array)
    fun table(other: Counter): String = other.bt.joinToString(",")

    // a nullable receiver, a smart cast, a lambda that captures the other instance
    fun orMinus(other: Counter?): Int = other?.n ?: -1

    fun ofAny(x: Any): Int = if (x is Counter) x.n else -2

    fun later(other: Counter): () -> Int = { other.n * 10 }

    // an instance of an open subclass (its interface embeds this one); Kotlin reaches the private member only through the type `Counter`
    fun ofMid(m: Mid): String {
        val c: Counter = m
        return c.label
    }

    open fun describe(): String = "$label n=$n bt=${bt.joinToString(",")}"

    // the companion and a nested class see the private members too; a type parameter bounded by the class
    companion object {
        fun peek(c: Counter): Int = c.n

        fun <T : Counter> generic(other: T): Int = other.n
    }

    class Inspector {
        fun look(c: Counter): String = c.label + ":" + c.n
    }
}

open class Mid(start: Int) : Counter(start) {
    override fun describe(): String = "mid " + super.describe()
}

class Plain(start: Int) : Counter(start)

// a private property read only through `this`: no accessor method; the name of the accessor is taken all the same (a member of that name is renamed),
// so that the Go names of the members depend on the declarations only
open class Quiet {
    private val q = 21

    private fun quietBase(): Int = q

    fun twice(): Int = quietBase() * 2
}

// a generic open class: `boxBase() *BoxBase[T]`
open class Box<T>(private var v: T) {
    fun swap(other: Box<T>) {
        val t = other.v
        other.v = v
        v = t
    }

    fun get(): T = v
}

// a sealed class (an abstract one is the same): its subclasses are in its package
sealed class Shape(private val sides: Int) {
    fun more(other: Shape): Boolean = sides > other.sides
}

class Square : Shape(4)

class Triangle : Shape(3)
