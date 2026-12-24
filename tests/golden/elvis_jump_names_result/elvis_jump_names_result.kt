// P-473: `val x = f() ?: return` names the result directly (`x := f(); if x == nil { return }`). The temporary stays where `null` is another Go value than the variable
// has (`Int?` is a pointer) and where the right side reads another `x`.
class Node(val name: String, var next: Node?, val items: MutableList<Int>) {
    val x: Int = 41

    fun find(n: Int): Node? = if (n > 0) this else null

    // the property `x` is `n_.X` in Go, no local hides it
    fun own(n: Int): Int {
        val x = find(n) ?: return x
        return x.items.size
    }
}

interface Shape {
    fun area(): Int
}

class Square(val s: Int) : Shape {
    override fun area() = s * s
}

val x = 1000

fun node(n: Int): Node? = if (n > 0) Node("n$n", null, mutableListOf(n)) else null
fun shape(n: Int): Shape? = if (n > 0) Square(n) else null
fun number(n: Int): Int? = if (n > 0) n else null
fun text(n: Int): String? = if (n > 0) "s$n" else null

fun name(n: Int): String {
    val found = node(n) ?: return "none"
    return found.name
}

fun area(n: Int): Int {
    val s = shape(n) ?: throw IllegalStateException("no shape")
    return s.area()
}

fun topLevel(n: Int): Int {
    val x = node(n) ?: return x
    return x.items.size
}

fun outerLocal(n: Int): String {
    val x = "outer"
    if (n > 5) {
        val x = node(n - 6) ?: return x
        return x.name
    }
    return x
}

fun outerInLambda(n: Int): String {
    val x = "outer"
    if (n > 5) {
        val x = node(n - 6) ?: return listOf(1).map { x + it }.first()
        return x.name
    }
    return x
}

fun outerParameter(x: Node): Node {
    if (x.items.isEmpty()) {
        val x = x.next ?: return x
        return x
    }
    return x
}

fun sameBlock(x: Node): String {
    val x = x.next ?: return "last"
    return x.name
}

fun boxed(n: Int): Int {
    val v = number(n) ?: return -1
    return v + 1
}

fun length(n: Int): Int {
    val v = text(n) ?: return -1
    return v.length
}

fun <T : Any> generic(a: T?, d: T): T {
    val v = a ?: return d
    return v
}

fun walk(ns: List<Int>): String {
    val out = StringBuilder()
    for (n in ns) {
        val v = node(n) ?: continue
        if (v.items[0] == 3) break
        out.append(v.name)
    }
    var cur: Node? = Node("a", Node("b", null, mutableListOf()), mutableListOf())
    while (true) {
        val c = cur ?: break
        out.append(c.name)
        cur = c.next
    }
    return out.toString()
}

fun captured(n: Int): () -> String {
    val v = node(n) ?: return { "nothing" }
    v.next = Node("z", null, mutableListOf())
    return { v.name + v.items.size }
}

fun inTry(n: Int): String {
    try {
        val v = node(n) ?: return "null"
        return v.name
    } finally {
        println("finally $n")
    }
}

fun main() {
    val root = Node("root", Node("kid", null, mutableListOf(1, 2, 3)), mutableListOf())
    println("${root.own(0)} ${root.own(1)}")
    println("${name(0)} ${name(1)} ${area(3)}")
    try {
        area(0)
    } catch (e: IllegalStateException) {
        println(e.message)
    }
    println("${topLevel(0)} ${topLevel(1)}")
    println("${outerLocal(1)} ${outerLocal(6)} ${outerLocal(7)}")
    println("${outerInLambda(1)} ${outerInLambda(6)} ${outerInLambda(7)}")
    println("${outerParameter(root).name} ${outerParameter(Node("solo", null, mutableListOf())).name}")
    println("${sameBlock(root)} ${sameBlock(Node("solo", null, mutableListOf()))}")
    println("${boxed(0)} ${boxed(4)} ${length(0)} ${length(4)} ${generic(null, "d")} ${generic("a", "d")}")
    println(walk(listOf(1, 0, 2, 3, 4)))
    println("${captured(0)()} ${captured(1)()}")
    println("${inTry(0)} ${inTry(1)}")
}
