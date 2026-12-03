// Q113 (P-17): Box<*> is a generated non-generic interface (BoxAny); the members that Kotlin lets through a star projection work, `is Box<*>` works.
class Box<T>(val v: T, val label: String) {
    fun get(): T = v

    fun describe(): String = "box " + label

    fun put(x: T): String = "put " + x
}

class Circle(val r: Int)

class Cell<T>(var cell: T?)

open class Shelf<T>(val item: T, val name: String) {
    open fun title(): String = "shelf " + name

    fun fetch(): T = item
}

class Books(val n: Int) : Shelf<Int>(n, "books") {
    override fun title(): String = "books " + n
}

abstract class Mark<T>(val tag: T) {
    abstract fun mark(): String
}

class Star(val s: String) : Mark<String>(s) {
    override fun mark(): String = "star " + s
}

class Anim(val label: String)

fun shelfTitle(s: Shelf<*>): String = s.title() + " / " + s.name + " / " + s.fetch()?.toString()

fun markOf(m: Mark<*>): String = m.mark() + " " + m.tag?.toString()

fun pickLabel(b: Box<out Anim>): String = b.get().label + " " + b.v.label

fun peek(b: Box<*>): Any? = b.get()

fun label(b: Box<*>): String = b.describe() + "/" + b.label

fun erase(b: Box<Int>): Box<*> = b

fun count(items: List<Box<*>>): Int {
    var n = 0
    for (b in items) if (b.get() != null) n++
    return n
}

fun test(x: Any): String =
    if (x is Box<*>) "box of " + x.describe() else "not a box"

fun firstLabel(b: Box<*>?): String = b?.label ?: "none"

fun main() {
    val ints = Box(41, "ints")
    val words = Box("hi", "words")
    println(peek(ints))
    println(peek(words))
    println(label(ints))
    println(label(words))
    println(erase(ints).describe())
    println(count(listOf(ints, words, Box<String?>(null, "empty"))))
    println(test(ints))
    println(test("plain"))
    println(test(Circle(1)))
    println(firstLabel(words))
    println(firstLabel(null))
    val any: Any = words
    val back = any as Box<String>
    println(back.get())
    println(ints.put(1))
    println(shelfTitle(Shelf(true, "plain")))
    println(shelfTitle(Books(3)))
    println(markOf(Star("x")))
    println(test(Books(1)))
    println(pickLabel(Box(Anim("cat"), "pets")))
}
