// P-392 (Q925): a type test or cast whose operand is an upcast to `Any` of a value whose Go type is no interface (a constant, a local `Int`, a class
// instance): `x as Any` is the value itself in Go, on which Go cannot assert (`3.(*Circle)` does not compile), so the assertion takes `any(x)`, the `any`
// that `rt.Is` / `rt.As` get too. An untyped constant keeps its Kotlin type in the `any` (`3L as Any` is `int64(3)`, `2.5f` a float32), and a local
// initialized by such an upcast is an `any` (`val k = n as Any` is `var k any = n`). The answers are Kotlin's: null, false, ClassCastException.
interface Shape {
    fun area(): Int
}

class Circle(val r: Int) : Shape {
    override fun area(): Int = 3 * r * r

    override fun toString(): String = "Circle($r)"
}

class Box<T>(val v: T)

data class Point(val x: Int, val y: Int)

fun show(v: Any?): String = v?.toString() ?: "null"

// `as?` into a variable (the type assertion of the site) and as an argument
fun safeCasts(): String {
    val a = (3 as Any) as? Circle
    val b = (2.5 as Any) as? Shape
    val c = ("s" as Any) as? Box<*>
    val d = (true as Any) as? String
    val e = ("s" as Any) as? String
    val f = (null as Any?) as? Circle
    val g = (3L as Any) as? Circle
    val h = (2.5f as Any) as? Shape
    val i = ('c' as Any) as? Box<*>
    return "${show(a)} ${show(b)} ${show(c)} ${show(d)} ${show(e)} ${show(f)} ${show(g)} ${show(h)} ${show(i)} ${show((7 as Any) as? Circle)} ${show(("t" as Any) as? String)}"
}

// `is` / `!is` as a value and as a condition
fun tests(): String {
    val a = (3 as Any) is Circle
    val b = (2.5 as Any) !is Shape
    val c = ("s" as Any) is Box<*>
    val d = (true as Any) is String
    val e = (null as Any?) is Circle
    var conds = ""
    if ((3 as Any) is Shape) conds += "shape " else conds += "noshape "
    if (("s" as Any) !is Circle) conds += "notcircle " else conds += "circle "
    if ((3 as Any) is Int && (3 as Any) !is Shape) conds += "int"
    return "$a $b $c $d $e $conds"
}

// an untyped constant keeps its Kotlin type in the `any`
fun typedConstants(): String {
    val a = (3L as Any) is Long
    val b = (3L as Any) is Int
    val c = (2.5f as Any) is Float
    val d = (2.5f as Any) is Double
    val e = (3u as Any) is UInt
    val f = (-3L as Any) as? Long
    val g = (2.5f as Number) is Float
    val k = 7L as Any
    return "$a $b $c $d $e ${show(f)} $g ${k is Long}"
}

// `as` succeeds or throws Kotlin's ClassCastException
fun hardCasts(): String {
    val out = StringBuilder()
    for (v in listOf<() -> Any>({ (3 as Any) as Circle }, { ("s" as Any) as Shape }, { (3L as Any) as Int }, { 3L as Int }, { ("s" as Any) as String }, { (3 as Any) as Int })) {
        try {
            out.append(show(v())).append(" ")
        } catch (ex: ClassCastException) {
            out.append("cce ")
        }
    }
    return out.toString().trim()
}

// a type switch on such a subject
fun switches(x: Int): String {
    val first = when (3 as Any) {
        is Circle -> "circle"
        is String -> "string"
        else -> "other"
    }
    val second = when (val s = x as Any) {
        is Shape -> "shape ${s.area()}"
        is Int -> "int ${s + 1}"
        else -> "other"
    }
    val third = when (2.5f as Any) {
        is Double -> "double"
        is Float -> "float"
        else -> "other"
    }
    return "$first $second $third"
}

// not a constant: a local, a class instance, a local initialized by the upcast, smart casts after `is`
fun nonConstants(n: Int): String {
    val m = n * 2
    val a = (m as Any) as? Circle
    val b = (Point(1, 2) as Any) as? Shape
    val c = (Circle(2) as Any) as? Shape
    val k = m as Any
    val d = k as? Circle
    val p = Point(3, 4) as Any
    var r = "${show(a)} ${show(b)} ${c?.area()} ${show(d)}"
    if (k is Circle) r += " circle ${k.r}" else r += " not circle"
    if (p is Shape) r += " shape" else r += " not shape"
    if (p is Point) r += " point ${p.x}"
    var v = m as Any
    v = "now a string"
    if (v is String) r += " ${v.length}"
    return r
}

// a top-level property initialized by the upcast is an `any` too
val top = 5 as Any
val topLong = 9L as Any

fun properties(): String = "${show(top as? Circle)} ${top is Int} ${topLong is Long} ${topLong is Int}"

open class Base(val n: Int)

class Derived(n: Int) : Base(n), Shape {
    override fun area(): Int = n * n
}

// a type parameter bounded by a class is its Go type parameter, not an interface
fun <T : Base> generic(t: T): String {
    val a = (t as Any) as? Shape
    return "${a?.area()} ${(t as Any) is Shape}"
}

// the smart cast of `x` to a class is the narrowed pointer: its upcast to `Any` is asserted as `any(_t1)`
fun smartThenUpcast(x: Any): String {
    if (x is Circle) {
        val s = (x as Any) as? Shape
        return "circle ${s?.area()}"
    }
    return "other"
}

// a box goes into the `any` as its value or nil
fun boxed(n: Int?): String {
    val a = (n as Any?) as? Circle
    val b = (n as Any?) as? Int
    return "${show(a)} ${show(b)}"
}

fun main() {
    println(properties())
    println("${generic(Derived(3))} ${generic(Base(2))}")
    println("${smartThenUpcast(Circle(1))} ${smartThenUpcast("x")}")
    println("${boxed(4)} ${boxed(null)}")
    println(safeCasts())
    println(tests())
    println(typedConstants())
    println(hardCasts())
    println(switches(4))
    println(nonConstants(5))
}
