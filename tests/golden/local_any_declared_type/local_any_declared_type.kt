interface Shape { fun area(): Int }

class Sq(val s: Int) : Shape { override fun area() = s * s }

class Tag(val name: String)

open class Base(val name: String)

fun describe(x: Any?): String = when (x) {
    null -> "null"
    is String -> "string ${x.length}"
    is Int -> "int $x"
    is Shape -> "shape ${x.area()}"
    else -> "other"
}

fun count(): Int = 3

fun label(): String = "hello"

fun maybe(b: Boolean): Int? = if (b) 7 else null

fun makeShape(): Shape = Sq(2)

fun maybeTag(b: Boolean): Tag? = if (b) Tag("m") else null

// a value of a type parameter is erased to `any` already: short form
fun <T> erased(t: T): String {
    val a: Any? = t
    return describe(a)
}

// a class-bounded type parameter keeps its Go type `T`: declared at `any`
fun <T : Base> bounded(t: T): String {
    var a: Any = t
    if (a is Base) a = a.name.length
    return describe(a)
}

fun main() {
    val count = count()
    val name = label()

    // a `var` of `Any` holding an Int, then a String
    var localAny: Any = count
    println(describe(localAny))
    localAny = "t"
    println(describe(localAny))

    // a `val` of `Any` holding a String, smart cast
    val v: Any = name
    if (v is String) println(v.length)
    if (v is Int) println("no") else println("not an int")

    // `Any?` of a typed value, later null
    var n: Any? = count
    println(describe(n))
    n = null
    println(describe(n))

    // `Any?` of a nullable value type
    val boxed: Any? = maybe(true)
    if (boxed is Int) println(boxed + 1)
    val noBox: Any? = maybe(false)
    println(noBox == null)

    // `Comparable<*>` of a typed value, smart cast and reassignment
    var c: Comparable<*> = name
    if (c is String) println(c.uppercase())
    c = count
    println(describe(c))

    // `Any` of an interface value: a type test for an unrelated type is valid
    val s: Any = makeShape()
    println(s is String)
    if (s is Sq) println(s.s)

    // the Go types agree: short declarations
    val same: Any = v
    println(describe(same))
    val tag = Tag("k")
    println(tag.name)
    val untyped: Any = 1
    println(describe(untyped))

    // a nullable class reference is converted to `any` already: short form
    val r: Any? = maybeTag(true)
    if (r is Tag) println(r.name)
    val r2: Any? = maybeTag(false)
    println(r2 == null)

    println(erased(5))
    println(erased<String?>(null))
    println(bounded(Base("abcd")))

    // nested in a lambda
    val f = { k: Int ->
        var inner: Any = k
        if (k > 1) inner = "big"
        describe(inner)
    }
    println(f(1))
    println(f(2))
}
