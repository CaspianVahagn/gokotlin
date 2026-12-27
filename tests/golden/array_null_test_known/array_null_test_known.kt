// P-691: a null test that Kotlin knows to be unnecessary, of an array: `o?.size` after `o!!`
class Holder(val names: Array<String>?, val numbers: IntArray)

fun make(name: String): IntArray {
    println("make $name")
    return intArrayOf(1, 2)
}

fun smartCast(o: Array<String>?) {
    println(o!!.size)
    println(o?.size)
    println((o ?: return).size)
    println("${o == null} ${o != null}")
    println(o?.isEmpty())
    for (i in o?.indices ?: return) println(o[i])
    o?.forEach { println(it) }
}

fun inBranch(o: IntArray?) {
    if (o != null) println(o?.size) else println("null ${o?.size}")
    if (o == null) return
    println(o?.sum())
    println(o?.getOrNull(7) ?: -1)
}

fun notNullable(o: Array<Int>, h: Holder) {
    println(o?.size)
    println(if (o == null) "null" else "array")
    println(h.numbers?.size)
    println(make("a")?.size)
    println(make("b") == null)
    if (h.names != null) println(h.names?.size)
}

fun main() {
    smartCast(arrayOf("x", "y"))
    inBranch(intArrayOf(3, 4))
    inBranch(null)
    notNullable(arrayOf(1), Holder(arrayOf("n"), IntArray(0)))
    notNullable(emptyArray(), Holder(null, IntArray(3)))
}
