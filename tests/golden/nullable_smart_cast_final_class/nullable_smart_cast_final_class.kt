// P-212: the smart cast of a nullable value (an interface, an open class, Any?, a type parameter) to a nullable class or interface (`T?`, after
// `if (s !is Sq?) return`) keeps null: `rt.AsOrNilCast[*Sq](s, "Sq")` (the cast of `s as Sq?`), not the plain type assertion `s.(*Sq)`, which panics
// on a nil interface. Read as a `when` subject, an argument, a local, the receiver of `?.`, an elvis operand, a comparison with null and a result; also
// after `s is Sq || s == null` and in a `when` branch `null, is Sq ->`.
interface Shape {
    fun area(): Int
}

interface Named : Shape {
    val name: String
}

class Sq(val side: Int) : Shape {
    override fun area(): Int = side * side
    override fun toString(): String = "Sq($side)"
}

class Circle(val r: Int) : Named {
    override val name: String get() = "circle"
    override fun area(): Int = 3 * r * r
}

open class Base(val id: Int)

class Derived(id: Int) : Base(id) {
    override fun toString(): String = "Derived($id)"
}

fun subject(s: Shape?): String {
    if (s !is Sq?) return "other"
    return when (s) {
        is Sq -> "sq"
        else -> "null"
    }
}

fun describe(q: Sq?): String = if (q == null) "none" else "side ${q.side}"

fun argument(s: Shape?): String {
    if (s !is Sq?) return "other"
    return describe(s)
}

fun local(s: Shape?): String {
    if (s !is Sq?) return "other"
    val q: Sq? = s
    return "local ${q?.side}"
}

fun safeCall(s: Shape?): String {
    if (s !is Sq?) return "other"
    return "safe ${s?.side}"
}

fun elvis(s: Shape?): Int {
    if (s !is Sq?) return -1
    return s?.side ?: 0
}

fun isNull(s: Shape?): Boolean {
    if (s !is Sq?) return false
    return s == null
}

fun result(s: Shape?): Sq? {
    if (s !is Sq?) return null
    return s
}

fun toInterface(s: Shape?): String {
    if (s !is Named?) return "other"
    val n: Named? = s
    return "named ${n?.name}"
}

fun openClass(b: Base?): String {
    if (b !is Derived?) return "other"
    return "derived ${b?.id}"
}

fun fromAny(x: Any?): String {
    if (x !is Sq?) return "other"
    return "any ${x?.side}"
}

fun <T> generic(x: T): String {
    if (x !is Sq?) return "other"
    return "generic ${x?.side}"
}

fun subjectInIf(s: Shape?): String {
    if (s is Sq?) {
        return when (s) {
            null -> "null in if"
            else -> "sq in if ${s.side}"
        }
    }
    return "other in if"
}

fun either(s: Shape?): String {
    if (s is Sq || s == null) return "sq or null ${s?.side}"
    return "other"
}

fun branch(s: Shape?): String = when (s) {
    null, is Sq -> "when ${s?.side}"
    else -> "else"
}

fun main() {
    for (s in listOf<Shape?>(Sq(2), null, Circle(1))) {
        println(subject(s))
        println(argument(s))
        println(local(s))
        println(safeCall(s))
        println(elvis(s))
        println(isNull(s))
        println(result(s))
        println(toInterface(s))
        println(subjectInIf(s))
        println(either(s))
        println(branch(s))
    }
    println(openClass(Derived(7)))
    println(openClass(null))
    println(openClass(Base(1)))
    println(fromAny(Sq(3)))
    println(fromAny(null))
    println(fromAny("x"))
    println(generic(Sq(4)))
    println(generic<Shape?>(null))
    println(generic(1))
}
