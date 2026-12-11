// P-216: a `when` branch `is T?` of a type switch takes a null subject, as in Kotlin: its case lists `nil` (`case *Sq, nil:`), the first branch that admits
// null takes it (Go allows one `nil` case, a later `is T?` drops it), and its reads are the smart cast of P-212 (the binding has the subject's type there).
// Subjects: an interface, `Any?`, a nullable final class, a box, a `when (val x = ...)` subject, a type parameter; `is Int?` / `is String?` of an `Any?`,
// `is Sq` before `is Sq?` (only null reaches the second), `is Nothing?`; `!is Sq?` and `null ->` keep the if chain.
interface Shape {
    fun area(): Int
}

class Sq(val side: Int) : Shape {
    override fun area(): Int = side * side
    override fun toString(): String = "Sq($side)"
}

class Circle(val r: Int) : Shape {
    override fun area(): Int = 3 * r * r
}

class Tri(val b: Int) : Shape {
    override fun area(): Int = b
}

// the ticket's form
fun f(s: Shape?): String = when (s) {
    is Circle -> "circle"
    is Sq? -> "sq or null ${s?.side}"
    else -> "other"
}

// statement position, the branch reads the subject as a `Sq?` in a local and an elvis
fun statement(s: Shape?): String {
    var r = "?"
    when (s) {
        is Sq? -> {
            val q: Sq? = s
            r = "statement ${q?.side ?: -1}"
        }
        is Circle -> r = "statement circle ${s.r}"
    }
    return r
}

// an earlier `is T?` takes null, a later one only its type; a branch that narrows next to one that does not
fun first(a: Any?): String = when (a) {
    is Circle? -> "circle or null ${a?.r}"
    is Sq? -> "sq ${a.side}"
    is Tri -> "tri ${a.b}"
    else -> "other"
}

// `is Sq` before `is Sq?`: only null reaches the second branch
fun sqThenNullable(s: Shape?): String = when (s) {
    is Sq -> "sq ${s.side}"
    is Sq? -> "null ${s?.side}"
    else -> "other"
}

// boxes: `is Int?` and `is String?` of an `Any?` (the branch does not read the subject: the smart cast of an `Any?` to `Int?` is reported, Q563)
fun boxes(a: Any?): String = when (a) {
    is String -> "string ${a.length}"
    is Int? -> "int or null"
    else -> "other"
}

fun strings(a: Any?): String = when (a) {
    is Int -> "int ${a + 1}"
    is String? -> "string or null"
    else -> "other"
}

// a nullable final class as the subject (`rt.IfaceOrNil`), `is Nothing?` is the null test
fun finalSubject(q: Sq?): String = when (q) {
    is Sq -> "final ${q.side}"
    is Nothing? -> "final null"
    else -> "final other"
}

// a box as the subject (`rt.AnyOrNil`)
fun boxSubject(n: Int?): String = when (n) {
    is Int -> "box ${n + 1}"
    is Nothing? -> "box null"
    else -> "box other"
}

// a sealed subject: `is Leaf?` covers null, so the `when` is exhaustive without `else` (no `default`)
sealed interface Node

class Leaf(val v: Int) : Node

class Fork(val l: Node, val r: Node) : Node

fun sealedNullable(n: Node?): String = when (n) {
    is Fork -> "fork"
    is Leaf? -> "leaf or null ${n?.v}"
}

// every branch returns: the switch without a `default` ends the function
fun returns(n: Node?): String {
    when (n) {
        is Fork -> return "returns fork"
        is Leaf? -> return "returns leaf or null ${n?.v}"
    }
}

// a type of an earlier case leaves a later case with one type: the binding is a temporary, the branch reads the subject
fun reduced(s: Shape?): String = when (s) {
    is Circle -> "reduced circle ${s.r}"
    is Circle, is Sq -> "reduced ${s.area()}"
    is Tri? -> "reduced tri or null ${s?.b}"
    else -> "reduced other"
}

fun make(k: Int): Shape? = when (k) {
    0 -> null
    1 -> Sq(5)
    2 -> Circle(6)
    else -> Tri(7)
}

// a subject variable
fun subjectVariable(k: Int): String = when (val x = make(k)) {
    is Circle -> "val circle ${x.r}"
    is Sq? -> "val sq or null ${x?.side}"
    else -> "val other"
}

// a type parameter
fun <T> generic(t: T): String = when (t) {
    is Circle -> "generic circle"
    is Sq? -> "generic sq or null ${t?.side}"
    else -> "generic other"
}

// `!is Sq?` and `null ->` are no type switch: the if chain
fun notIs(s: Shape?): String = when (s) {
    !is Sq? -> "not sq"
    else -> "sq or null ${s?.side}"
}

fun nullFirst(s: Shape?): String = when (s) {
    null -> "null first"
    is Sq? -> "sq ${s.side}"
    else -> "other"
}

fun main() {
    val shapes = listOf<Shape?>(null, Sq(2), Circle(3), Tri(4))
    for (s in shapes) {
        println(f(s))
        println(statement(s))
        println(first(s))
        println(sqThenNullable(s))
        println(notIs(s))
        println(nullFirst(s))
        println(generic(s))
        println(reduced(s))
    }
    for (a in listOf<Any?>(null, 1, "ab", 2.5, Circle(1), Sq(3))) {
        println(boxes(a))
        println(strings(a))
        println(first(a))
    }
    println(finalSubject(null))
    println(finalSubject(Sq(8)))
    println(boxSubject(null))
    println(boxSubject(9))
    println(sealedNullable(null))
    println(sealedNullable(Leaf(4)))
    println(sealedNullable(Fork(Leaf(1), Leaf(2))))
    println(returns(null))
    println(returns(Leaf(5)))
    println(returns(Fork(Leaf(1), Leaf(2))))
    for (k in 0..3) println(subjectVariable(k))
    println(generic<Sq?>(null))
    println(generic(Sq(1)))
    println(generic(10))
}
