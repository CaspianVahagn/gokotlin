// P-233 (GK-074): the arguments of a call of a function value (`f(x)`, `f.invoke(x)`, `f?.invoke(x)`, a property, a parameter, an extension function type)
// are converted to the parameter types of the function type as the arguments of any other call are: a value into a box (`rt.Ptr`), a box or a nil class
// into an `Any?` / an interface, a list into a list of a wider element type, a ByteArray into an `Any`, a function into a function type of another Go type.
interface Shape {
    fun area(): Int
}

class Circle(val r: Int) : Shape {
    override fun area(): Int = r * 3
    override fun toString(): String = "Circle($r)"
}

class Holder(val cb: (Long?) -> String, var maybe: ((Long?) -> Unit)?) {
    fun fire(n: Long): String = cb(n)
}

fun describeAny(a: Any?): String = when (a) {
    null -> "null"
    is ByteArray -> "bytes " + a.size
    is Int -> "int " + a
    is Long -> "long " + a
    is Circle -> "circle " + a.r
    else -> "other " + a
}

class Event<T>(val handler: (T?) -> String) {
    fun fire(x: T): String = handler(x)
}

fun takesNullable(v: Long?): String = "ref " + v

fun <T> optional(x: T, f: (T?) -> String): String = f(x)

fun <T> optionalNull(f: (T?) -> String): String = f(null)

fun <T : Any> erased(x: T, f: (Any?) -> String): String = f(x)

fun runLong(n: Long, block: (Long?) -> String): String = block(n)

fun runInvoke(n: Long, block: (Long?) -> String): String = block.invoke(n)

fun <T> viaGeneric(x: T, f: (T) -> String): String = f(x)

fun log(n: Long): Long {
    println("log $n")
    return n
}

fun makeLong(): (Long?) -> String = { v -> "made " + v }

fun main() {
    // a value into a box: `(Long?) -> R`
    val f: (Long?) -> String = { v -> "got " + v }
    val n: Long = 5
    println(f(n))
    println(f(null))
    println(f.invoke(n))
    println(f(7))
    println(f(n + 1))
    val boxed: Long? = 8
    println(f(boxed))
    println(makeLong()(n))
    println(runLong(n, f))
    println(runInvoke(n) { v -> "block " + v })
    val fs: List<(Long?) -> String> = listOf(f)
    println(fs[0](n))

    // the arguments are evaluated in their order, each converted
    val two: (Long?, Long?) -> String = { a, b -> "$a, $b" }
    println(two(log(1), log(2)))

    // `Any?` erasure: a value as it is, a box as its value or nil, a constant of its own type
    val anyF: (Any?) -> String = { a -> describeAny(a) }
    val i = 3
    val boxedInt: Int? = 4
    val noInt: Int? = null
    println(anyF(i))
    println(anyF(boxedInt))
    println(anyF(noInt))
    println(anyF(6L))
    println(anyF(Circle(1)))

    // interface widening: a class, a nil class as the nil interface
    val shapeF: (Shape) -> Int = { s -> s.area() }
    println(shapeF(Circle(2)))
    val maybeShape: (Shape?) -> String = { s -> if (s == null) "no shape" else "shape " + s.area() }
    val noCircle: Circle? = null
    val someCircle: Circle? = Circle(3)
    println(maybeShape(noCircle))
    println(maybeShape(someCircle))

    // a list of a wider element type, a MutableList as a List
    val listF: (List<Any>) -> String = { xs -> "" + xs.size + " " + xs }
    val ints: List<Int> = listOf(1, 2)
    println(listF(ints))
    val mutable = mutableListOf(3, 4, 5)
    val sum: (List<Int>) -> Int = { xs -> xs.sum() }
    println(sum(mutable))

    // a ByteArray into an `Any` is the []byte view (P-235); the way back reads it
    val bytesF: (Any) -> String = { a -> describeAny(a) }
    println(bytesF("ab".toByteArray()))

    // a function value of another Go func type: an adapter
    val mk: () -> Circle = { Circle(4) }
    val useShape: (() -> Shape) -> Int = { g -> g().area() }
    println(useShape(mk))

    // a property, a nullable property, `?.invoke`
    val h = Holder({ v -> "cb " + v }, null)
    println(h.fire(9))
    println(h.cb(n))
    h.maybe?.invoke(n)
    h.maybe = { v -> println("maybe " + v) }
    h.maybe?.invoke(n)
    h.maybe?.invoke(null)

    // an extension function type: `x.ext()` and `ext(x)`
    val ext: Long?.() -> String = { "ext " + this }
    println(n.ext())
    println(ext(n))
    val shapeExt: Shape.(Int) -> Int = { k -> area() * k }
    println(Circle(1).shapeExt(2))

    // a callable reference (`KFunction1`)
    val ref = ::takesNullable
    println(ref(n))

    // a type parameter of the declaration: the argument is the T itself, `null` its zero value, `Any?` its erasure (P-219)
    println(viaGeneric(n) { v -> "generic " + v })
    println(viaGeneric<Long?>(n) { v -> "nullable generic " + v })
    val event = Event<Long?> { v -> "event " + v }
    println(event.fire(n))
    println(event.handler(n))
    println(event.handler(null))
    println(optional<Long?>(n) { v -> "optional " + v })
    println(optionalNull<Long?> { v -> "optional " + v })
    println(erased(n) { v -> "erased " + v })
}
