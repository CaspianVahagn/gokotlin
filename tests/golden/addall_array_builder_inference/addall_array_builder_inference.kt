// Q852 (P-337): `addAll(array)` has Kotlin's single `Array<out E>` form, so builder inference does not capture an `out` element type
// (`buildList { addAll(outArray) }` was "Receiver type 'MutableList<CapturedType(out ...)>' contains out projection"); an array of the list's own
// element type is still one Go `append`, an array of a subtype (also through an `inline` function) a loop that converts each element.

typealias LineOption = (MutableList<String>) -> Unit

// goktmark's shape: an `Array<out T>` property, and a local of the same name built from it
private class LineExtension(private val opts: Array<out LineOption>, private val extra: LineOption?) {
    fun options(): List<LineOption> {
        val opts = buildList {
            addAll(opts)
            extra?.let { add(it) }
        }
        return opts
    }
}

private fun lineExtension(vararg opts: LineOption): LineExtension = LineExtension(opts, null)

fun withVararg(vararg xs: String): List<String> = buildList {
    addAll(xs)
    add("last")
}

fun literal(): List<String> = buildList { addAll(arrayOf("a", "b")) }

open class Shape(val name: String)

class Circle(val r: Int) : Shape("circle$r")

fun applied(out: Array<out Shape>): List<Shape> = mutableListOf<Shape>().apply { addAll(out) }

// another Go slice type: `[]*Circle` into `[]Shape`
fun appliedSubtype(cs: Array<Circle>): List<Shape> = mutableListOf<Shape>().apply { addAll(cs) }

fun widened(vararg cs: Circle): List<Shape> {
    val a: Array<out Shape> = cs
    return mutableListOf<Shape>().apply { addAll(a) }
}

// once inlined, `a` is the caller's `Array<Circle>` although typed `Array<out Shape>`
@Suppress("NOTHING_TO_INLINE")
inline fun <T> addInto(l: MutableList<T>, a: Array<out T>) {
    l.addAll(a)
}

fun names(xs: List<Shape>): String = xs.joinToString(",") { it.name }

fun main() {
    val log = mutableListOf<String>()
    for (o in lineExtension({ it.add("one") }, { it.add("two") }).options()) o(log)
    for (o in LineExtension(arrayOf<LineOption>({ it.add("three") }), { it.add("four") }).options()) o(log)
    println(log)
    println(withVararg("x", "y"))
    println(withVararg())
    println(literal())
    println(names(applied(arrayOf(Shape("s"), Circle(1)))))
    println(names(appliedSubtype(arrayOf(Circle(2), Circle(3)))))
    println(names(widened(Circle(4))))
    val shapes = mutableListOf<Shape>(Shape("first"))
    addInto(shapes, arrayOf(Circle(5)))
    addInto(shapes, arrayOf(Shape("t")))
    println(names(shapes))
}
