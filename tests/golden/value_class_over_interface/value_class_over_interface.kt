// P-327 (MK-26): a value class over an interface (or a class, a nullable type) cannot be a named Go type with methods ("invalid receiver type"); it is a
// struct of one field (`type Html struct { w_ BufWriter }`) with the same value receivers. A receiver lambda over it whose members are inline (the HTML
// DSL of goktmark) makes no wrapper at all: the inlined body writes on the writer itself.
interface BufWriter {
    fun writeString(s: String): Int
}

class Out : BufWriter {
    val sb = StringBuilder()
    override fun writeString(s: String): Int { sb.append(s); return s.length }
}

interface Named {
    fun name(): String
}

value class Html(val w: BufWriter) : Named {
    inline fun tag(name: String, body: Html.() -> Unit) {
        w.writeString("<$name>")
        body()
        w.writeString("</$name>")
    }

    @Suppress("NOTHING_TO_INLINE")
    inline fun attr(name: String, value: String) {
        w.writeString(" $name=\"$value\"")
    }

    @Suppress("NOTHING_TO_INLINE")
    inline operator fun String.unaryPlus() {
        w.writeString(this)
    }

    // not inline: a method of the struct
    fun br() { w.writeString("<br>") }

    override fun name(): String = "html"
}

inline fun BufWriter.html(block: Html.() -> Unit) = Html(this).block()

// the goktmark shape: the writer is a parameter, every member inline, so the Go is `w.WriteString(...)` only
fun render(w: BufWriter, index: String) {
    w.html {
        tag("sup") {
            tag("a") { attr("href", "#fn:$index"); +"#fn:"; +index }
        }
    }
}

// the argument is not a value that stays: it is evaluated once, into a temporary of the property's type
fun renderFresh(): String {
    val o = Out()
    Out().html { +"lost" }
    o.html { tag("p") { +"x" } }
    return o.sb.toString()
}

// a user variable of the same name in the block: the wrapper stays (`_t1.W()`), so the inner `w` is the user's and the writer is not hidden
fun shadowed(w: BufWriter) {
    w.html {
        val w = "inner"
        +w
    }
}

// a value class over a class and over a nullable type: the struct form too
class Tag(val name: String)

value class Wrapped(val t: Tag) {
    fun show(): String = "<" + t.name + ">"
}

value class MaybeName(val s: String?) {
    fun orDefault(): String = s ?: "none"
}

data class Point(val x: Int, val y: Int)

value class At(val p: Any) {
    fun describe(): String = "at " + p
}

fun takeNamed(n: Named?): String = if (n == null) "null" else n.name()

// `==` of a value class that Go's `==` cannot compare as Kotlin does (a slice, a map inside; a value class over one) is its `Equals`
value class Ids(val xs: List<Int>)

value class Lookup(val m: Map<String, Int>)

value class Outer(val ids: Ids)

// a value class over the struct form is the named type of that struct
value class Nested(val h: Html)

fun main() {
    val o = Out()
    render(o, "1")
    println(o.sb.toString())
    println(renderFresh())
    val s = Out()
    shadowed(s)
    println(s.sb.toString())

    // the wrapper as a value: members, equality, toString, nullable, collections, an interface it implements
    val h = Html(o)
    h.br()
    println(o.sb.toString())
    println(h.w === o)
    println(h == Html(o))
    println(h == Html(Out()))
    val maybe: Html? = if (o.sb.toString().isNotEmpty()) h else null
    println(maybe == null)
    println(maybe == h)
    val none: Html? = null
    println(none == h)
    println(takeNamed(h))
    println(takeNamed(maybe))
    val hs = listOf(h, Html(s))
    println(hs.size)
    println(hs.map { it.name() })
    val any: Any = h
    println(any is Html)

    val w = Wrapped(Tag("b"))
    println(w.show())
    println(w.t.name)
    println(MaybeName(null).orDefault() + " " + MaybeName("ann").orDefault())
    println(MaybeName(null) == MaybeName(null))
    // equality of the property is Kotlin's equals (a data class inside): equal, as on the JVM
    println(At(Point(1, 2)) == At(Point(1, 2)))
    println(At(Point(1, 2)).describe())
    println(At(Point(1, 2)))

    println(Ids(listOf(1)) == Ids(listOf(1)))
    val a: Ids? = Ids(listOf(2))
    val b: Ids? = Ids(listOf(2))
    println(a == b)
    println(Lookup(mapOf("a" to 1)) == Lookup(mapOf("a" to 1)))
    println(Outer(Ids(listOf(3))) == Outer(Ids(listOf(3))))
    println(Nested(Html(o)) == Nested(h))
    println(Nested(h).h.w === o)
    // keys stored by hashCode / equals
    println(setOf(Html(o), h).size)
    println(mapOf(h to 1)[Html(o)])
}
