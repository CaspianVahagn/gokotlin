// P-218 (Q565): a type test, cast or type switch whose operand is a value of a type parameter `T` sees Kotlin's `Any?`: a `T` instantiated with a nullable
// class holds null as a typed nil pointer and a `T = Int?` holds a box, so the operand is `rt.Erase(t)` (nil for any nil, the value of a box) where `T` may be
// nullable or a box (an `rt.Opt` too). A `T` bounded by a class of the program keeps `any(t)` (never nil, never a box); an unchecked `t as R` to a type parameter keeps it too.
open class Shape

class Circle(val r: Int) : Shape()

class Sq(val side: Int) : Shape()

interface Named {
    fun name(): String
}

class Tag(val n: String) : Named {
    override fun name(): String = n
}

object Marker

// the ticket's three forms
fun <T> g(t: T): String = when (t) {
    is Circle -> "circle"
    is Sq? -> "sq or null"
    else -> "other"
}

fun <T> c(t: T): String = if (t is Circle) "circle" else "other"

fun <T> b(t: T): String = when (t) {
    is Int -> "int"
    else -> "other"
}

// the branches read the smart cast: a box is its value, a class its pointer
fun <T> reads(t: T): String = when (t) {
    is Int -> "int ${t + 1}"
    is Circle -> "circle ${t.r}"
    is String -> "string ${t.length}"
    null -> "null"
    else -> "other"
}

// statement position, a `when (val x = t)` subject, an object branch
fun <T> statement(t: T): String {
    var r = "?"
    when (val x = t) {
        Marker -> r = "marker"
        is Sq -> r = "sq ${x.side}"
        is Int -> r = "int ${x * 2}"
    }
    return r
}

// the if chain of a smart cast, `!is`, `is Any`, `is T?`
fun <T> tests(t: T): String {
    val parts = ArrayList<String>()
    if (t is Int) parts.add("int ${t + 10}")
    if (t !is Circle) parts.add("not circle")
    if (t is Any) parts.add("any")
    if (t is Circle?) parts.add("circle or null")
    if (t is Int && t > 2) parts.add("big")
    return parts.joinToString(",")
}

// casts: `as` of null is the NullPointerException, `as?` null, `as T?` keeps null, a box casts to its value
fun <T> asCircle(t: T): String = try {
    "as ${(t as Circle).r}"
} catch (e: NullPointerException) {
    "npe"
} catch (e: ClassCastException) {
    "cce"
}

fun <T> asInt(t: T): String = try {
    "as ${(t as Int) + 1}"
} catch (e: NullPointerException) {
    "npe"
} catch (e: ClassCastException) {
    "cce"
}

fun <T> asAny(t: T): String = try {
    val a: Any = t as Any
    "any ${a is Int}"
} catch (e: NullPointerException) {
    "npe"
}

fun <T> safeCasts(t: T): String {
    val sc = t as? Circle
    val si = t as? Int
    val a = t as Any?
    return "${sc?.r} ${si?.plus(1)} ${a == null} ${a is Int}"
}

fun <T> asNullableInt(t: T): String = try {
    "${(t as Int?)?.plus(2)}"
} catch (e: ClassCastException) {
    "cce"
}

// `T : Any`: never null, but a `U & Any` of a `U = Int?` is the box
fun <T : Any> nonNull(t: T): String = if (t is Int) "int" else "other"

fun <U> outer(u: U): String = if (u != null) nonNull(u) else "null"

// a smart cast to `T & Any` after a null check, then a type switch
fun <T> checked(t: T): String {
    if (t == null) return "null"
    return when (t) {
        is Int -> "int ${t * 3}"
        else -> "other"
    }
}

// a bound that is a type parameter
fun <T, U : T> bounded(u: U): String = if (u is Circle) "circle" else "other"

// an interface bound: a `Named?` argument cannot be given, but the operand is erased (a value class could be boxed)
fun <T : Named> ofNamed(t: T): String = if (t is Tag) "tag ${t.n}" else "named"

// a class bound: every value is an instance, the operand stays `any(t)`
fun <T : Shape> ofShape(t: T): String = when (t) {
    is Circle -> "circle ${t.r}"
    else -> "shape"
}

// a `T?` of a class-bounded `T` in a declaration that also uses `List<T?>` is the Go type `T`: null is a typed nil there, the operand is erased
fun <T : Shape> legacy(xs: List<T?>): String = xs.map { x -> if (x is Circle) "circle" else "other" }.joinToString(",")

// an unchecked cast to a type parameter: the operand stays `any(t)`, so a box or a typed nil passes as itself
@Suppress("UNCHECKED_CAST")
fun <T, R> unchecked(t: T): R = t as R

// the `U?` of a generic declaration (an `rt.Opt[U]`) given as the `T` of another one: its value or null
fun <U> viaOpt(u: U?): String = b(u)

fun <U> viaOptLocal(u: U): String {
    val x: U? = u
    return reads(x)
}

// a property of a generic class
class Holder<T>(val v: T) {
    fun kind(): String = when (v) {
        is Int -> "int"
        is Circle -> "circle"
        else -> "other"
    }
}

fun main() {
    println("g: ${g<Circle?>(null)} ${g<Circle?>(Circle(1))} ${g<Sq?>(Sq(2))} ${g<Int?>(3)} ${g<Int?>(null)} ${g("x")}")
    println("c: ${c<Circle?>(null)} ${c<Circle?>(Circle(1))} ${c<Shape?>(Sq(2))} ${c<Int?>(3)} ${c("x")}")
    println("b: ${b<Int?>(3)} ${b<Int?>(null)} ${b(4)} ${b<Circle?>(null)} ${b("x")}")
    println("reads: ${reads<Int?>(3)} ${reads<Circle?>(Circle(5))} ${reads<String?>("abc")} ${reads<Circle?>(null)} ${reads<Int?>(null)} ${reads(2.5)}")
    println("statement: ${statement<Any?>(Marker)} ${statement<Sq?>(Sq(7))} ${statement<Int?>(4)} ${statement<Sq?>(null)} ${statement("x")}")
    println("tests: [${tests<Int?>(3)}] [${tests<Circle?>(null)}] [${tests<Circle?>(Circle(1))}] [${tests<Int?>(null)}] [${tests("x")}]")
    println("asCircle: ${asCircle<Circle?>(Circle(6))} ${asCircle<Circle?>(null)} ${asCircle<Int?>(3)}")
    println("asInt: ${asInt<Int?>(3)} ${asInt<Int?>(null)} ${asInt<Circle?>(null)} ${asInt("x")}")
    println("asAny: ${asAny<Int?>(3)} ${asAny<Circle?>(null)} ${asAny<Int?>(null)} ${asAny("x")}")
    println("safeCasts: ${safeCasts<Int?>(3)} | ${safeCasts<Circle?>(Circle(8))} | ${safeCasts<Circle?>(null)}")
    println("asNullableInt: ${asNullableInt<Int?>(3)} ${asNullableInt<Int?>(null)} ${asNullableInt<Circle?>(null)} ${asNullableInt<Circle?>(Circle(1))}")
    println("outer: ${outer<Int?>(3)} ${outer<Int?>(null)} ${outer<Circle?>(Circle(1))} ${outer(5)}")
    println("checked: ${checked<Int?>(3)} ${checked<Int?>(null)} ${checked<Circle?>(null)} ${checked<Circle?>(Circle(1))}")
    println("bounded: ${bounded<Shape?, Circle?>(null)} ${bounded<Shape?, Circle?>(Circle(1))} ${bounded<Any?, Int?>(3)}")
    println("named: ${ofNamed(Tag("t"))}")
    println("shape: ${ofShape(Circle(9))} ${ofShape(Sq(1))}")
    println("legacy: ${legacy(listOf(null, Circle(3), Sq(1)))} ${legacy<Circle>(listOf(null, Circle(4)))}")
    val boxed: Int? = unchecked<Int?, Int?>(3)
    val none: Circle? = unchecked<Circle?, Circle?>(null)
    println("unchecked: $boxed ${none == null}")
    println("viaOpt: ${viaOpt<Int>(3)} ${viaOpt<Int>(null)} ${viaOpt<Circle>(null)} ${viaOptLocal(4)} ${viaOptLocal<Circle?>(null)} ${viaOptLocal(Circle(2))}")
    println("holder: ${Holder<Int?>(1).kind()} ${Holder<Int?>(null).kind()} ${Holder<Circle?>(null).kind()} ${Holder<Circle?>(Circle(1)).kind()}")
}
