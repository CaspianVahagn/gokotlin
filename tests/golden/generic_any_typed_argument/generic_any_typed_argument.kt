// P-394 (Q945): a typed value whose Go type is not an interface (a `Long` local, a `*Circle`, a typed constant) given where a Go generic function's type
// parameter is an interface (`any`, `Shape`) that Go infers from another argument. Go infers no interface from an `int64` or a `*Circle`, so a call of a
// user generic keeps its Go type arguments (`AddTo[any](xs, l)`), and a Go package function of a template gets the value as the interface
// (`rt.ListContains(xs, any(l))`). Where every argument agrees, Go infers and nothing is added (`AddTo(ints, 3)`).
interface Shape {
    fun area(): Int
}

interface Named : Shape {
    val name: String
}

class Square(val side: Int) : Named {
    override fun area(): Int = side * side
    override val name: String get() = "square"
}

class Circle(val r: Int) : Shape {
    override fun area(): Int = 3 * r * r
    override fun toString(): String = "Circle($r)"
}

fun kinds(v: Any?): String = when (v) {
    null -> "null"
    is Int -> "Int"
    is Long -> "Long"
    is Float -> "Float"
    is Double -> "Double"
    is String -> "String"
    is Circle -> "Circle"
    is Square -> "Square"
    else -> "other"
}

fun <T> addTo(xs: MutableList<T>, v: T) {
    xs.add(v)
}

fun <T> firstOr(xs: List<T>, v: T): T = if (xs.isEmpty()) v else xs[0]

fun <T> addAll(xs: MutableList<T>, vararg vs: T) {
    for (v in vs) xs.add(v)
}

fun <T> MutableList<T>.push(v: T): MutableList<T> {
    add(v)
    return this
}

fun <T> orNull(xs: MutableList<T>, v: T?): String = if (v == null) "null" else kinds(xs.size)

class Bag<T>(val items: MutableList<T>, first: T) {
    init {
        items.add(first)
    }

    fun <R> tag(v: T, r: R): String = "${kinds(v)}/${kinds(r)}"
}

fun userGenerics(): String {
    val xs = mutableListOf<Any>()
    val l: Long = 7L
    val f = 1.5f
    val c = Circle(1)
    addTo(xs, l)
    addTo(xs, 4L)
    addTo<Any>(xs, f)
    addTo<Any>(xs, 2.5f)
    addTo(xs, c)
    addTo(xs, l + 1)
    // Go's defaults and agreeing arguments: no type arguments needed
    addTo(xs, 3)
    addTo(xs, "s")
    val ints = mutableListOf<Int>()
    addTo(ints, 3)
    val ls = mutableListOf<Long>()
    addTo(ls, l)
    // an interface element: a `*Circle` is no `Shape` to Go's inference
    val shapes = mutableListOf<Shape>()
    addTo(shapes, c)
    val ns = mutableListOf<Any?>()
    addTo(ns, l)
    addTo(ns, null)
    val e = mutableListOf<Any>()
    val d = firstOr(e, l)
    return "${xs.joinToString(" ") { kinds(it) }} | ${ints[0]} ${ls[0]} ${shapes[0].area()} | ${ns.joinToString(" ") { kinds(it) }} | ${kinds(d)}"
}

// more shapes of the same: a vararg, an extension receiver, an upcast, another interface, a function, a nullable parameter
fun moreGenerics(): String {
    val l = 9L
    val xs = mutableListOf<Any>()
    addAll(xs, l, 2.5f, 3)
    addAll(xs, 1, 2)
    xs.push(l).push(Circle(3))
    addTo(xs, l as Any)
    val n: Named = Square(2)
    val shapes = mutableListOf<Shape>()
    addTo(shapes, n)
    addTo(xs, n)
    addTo(xs, { 1 })
    val o = orNull(xs, l)
    // a nullable value is converted to the interface on the way (`rt.AnyOrNil`, `rt.IfaceOrNil[Shape]`): Go infers, no type arguments
    val maybe: Long? = if (xs.size > 100) null else 5L
    val nothing: Circle? = if (xs.size > 100) Circle(9) else null
    val ns = mutableListOf<Any?>()
    addTo(ns, maybe)
    val nshapes = mutableListOf<Shape?>()
    addTo(nshapes, nothing)
    val ints = mutableListOf(1)
    addAll(ints, 2, 3)
    ints.push(4)
    return "${xs.joinToString(" ") { kinds(it) }} | ${shapes[0].area()} $o ${ints.size} | ${kinds(ns[0])} ${nshapes[0] == null}"
}

fun classes(): String {
    val l = 5L
    val xs = mutableListOf<Any>()
    val b = Bag(xs, l)
    b.items.add("x")
    val t = b.tag(l, 2.5f) + " " + b.tag(l, "s")
    val shapes = mutableListOf<Shape>()
    Bag(shapes, Circle(2))
    return "${xs.joinToString(" ") { kinds(it) }} $t ${shapes[0].area()}"
}

// templates that call a Go package generic function
fun templates(): String {
    val l: Long = 7L
    val xs = mutableListOf<Any>(1, 7L, 2.5f, "s")
    val has = l in xs
    val at = xs.indexOf(l)
    val last = xs.lastIndexOf(l)
    xs.add(0, l)
    val removed = xs.remove(l)
    val after = xs.indexOf(l)
    val m = mutableMapOf<String, Any>("a" to 1)
    val g = m.getOrDefault("b", l)
    val c = Circle(1)
    val shapes = mutableListOf<Shape>(c)
    val hasC = c in shapes
    val atC = shapes.indexOf(c)
    shapes.add(0, Circle(2))
    val arr = arrayOf<Any>(1, 7L)
    return "$has $at $last $removed $after ${xs.joinToString(" ") { kinds(it) }} ${kinds(g)} $hasC $atC ${shapes.indexOf(c)} ${l in arr} ${arr.indexOf(l)}"
}

// `Any` values of a map in expression position (a map or set of `Any` keys is reported, P-18), another interface into a list of `Shape`
fun valuesAndInterfaces(): String {
    val l = 7L
    val vs = mutableMapOf<String, Any>("a" to 1)
    val named: Named = Square(1)
    val shapes = mutableListOf<Shape>()
    shapes.add(0, named)
    shapes.add(0, Circle(1))
    return "${kinds(vs.getOrDefault("b", l))} ${kinds(vs.getOrDefault("a", l))} ${kinds(vs.getOrDefault("c", 2.5f))} ${shapes.indexOf(named)} ${named in shapes}"
}

fun main() {
    println(userGenerics())
    println(moreGenerics())
    println(classes())
    println(templates())
    println(valuesAndInterfaces())
}
