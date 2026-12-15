// P-317 (RW-07): a class declared in a function that captures nothing is lifted to the file (an unexported Go type named after the function)
interface Shape {
    fun area(): Int
}

fun table() {
    data class Case(val input: String, val want: Int)
    val cases = listOf(Case("a", 1), Case("bb", 2), Case("ccc", 4))
    for (c in cases) println("$c ok=${c.input.length == c.want}")
    println(Case("a", 1) == cases[0])
    println(Case("a", 1).hashCode() == cases[0].hashCode())
    val (input, want) = cases[1]
    println("$input $want")
    println(cases[2].copy(want = 3))
}

fun shapes(): Int {
    open class Rect(val w: Int, val h: Int) : Shape {
        override fun area() = w * h
        override fun toString() = "Rect($w x $h)"
    }
    class Square(side: Int) : Rect(side, side)
    val all: List<Shape> = listOf(Rect(2, 3), Square(4))
    for (s in all) println("$s ${s is Square}")
    return all.sumOf { it.area() }
}

// two local classes of one name: one Go type each
fun twice(flag: Boolean): String {
    if (flag) {
        class Box(val v: Int) {
            fun show() = "box $v"
        }
        return Box(1).show()
    } else {
        class Box(val s: String) {
            fun show() = "Box[$s]"
        }
        return Box("x").show()
    }
}

// a class in a lambda of an inline function is one class; the function's result type names it
private fun made() = run {
    class Made(val v: Int) {
        val doubled = v * 2
    }
    Made(21)
}

// a generic local class (its own type parameter), and a local class in a member function
class Registry {
    fun pairs(): List<String> {
        class Entry<T>(val key: String, val value: T) {
            override fun toString() = "$key=$value"
        }
        return listOf(Entry("a", 1), Entry("b", true)).map { it.toString() }
    }
}

// a local class that throws and is caught by its type, with an expression in the supertype call
fun parse(s: String): Int {
    class ParseError(val input: String) : Exception("cannot parse '" + input.trim() + "'")
    try {
        if (s.isBlank() || !s.all { it.isDigit() }) throw ParseError(s)
        return s.toInt()
    } catch (e: ParseError) {
        println("${e.message} (${e.input.length})")
        return -1
    }
}

// a local class whose member makes an anonymous object
fun counter(): Int {
    class Counter(var n: Int) {
        fun next(): Shape = object : Shape {
            override fun area() = ++n
        }
    }
    val c = Counter(10)
    return c.next().area() + c.next().area()
}

// where else a class can be declared: a property initialiser, an init block, a stored lambda, a local function, a member of an object
val top = run { class P(val a: Int); P(3) }.a

class Svc {
    val label: String
    init {
        class Part(val s: String)
        label = Part("svc").s
    }
}

fun stored(): Int {
    val f = { class K(val a: Int); K(5).a }
    return f()
}

fun inLocalFun(): Int {
    fun helper(): Int {
        class H(val v: Int = 7)
        return H().v
    }
    return helper()
}

fun inObject(): String {
    val g = object : Shape {
        override fun area(): Int {
            class Word(val w: String)
            return Word("hi").w.length
        }
    }
    return "${g.area()}"
}

// a lambda of a user inline function is inlined twice: still one class
inline fun twiceRun(f: () -> Unit) { f(); f() }

fun inlined() {
    twiceRun {
        class Once(val n: Int)
        println(Once(1).n)
    }
}

// a data class as a map key and set element, a class that names itself, an abstract class, a class that nothing uses
fun keys(): Int {
    data class Key(val a: String, val b: Int)
    val m = mapOf(Key("a", 1) to 10, Key("b", 2) to 20)
    val s = setOf(Key("a", 1), Key("a", 1))
    return (m[Key("b", 2)] ?: 0) + s.size
}

fun nodes(): Int {
    class Node(val v: Int, val next: Node?)
    var n: Node? = Node(1, Node(2, Node(3, null)))
    var sum = 0
    while (n != null) { sum += n.v; n = n.next }
    return sum
}

fun abstracts(flag: Boolean): Int {
    abstract class Ab { abstract fun y(): Int; fun z() = y() + 1 }
    class Conc : Ab() { override fun y() = 1 }
    if (flag) {
        class Unused(val b: Int)
    }
    return Conc().z()
}

fun main() {
    table()
    println(shapes())
    println(twice(true) + " " + twice(false))
    println(made().doubled)
    println(Registry().pairs())
    println(parse("42") + parse(" x "))
    println(counter())
    println(top)
    println(Svc().label)
    println(stored())
    println(inLocalFun())
    println(inObject())
    inlined()
    println(keys())
    println(nodes())
    println(abstracts(true))
}
