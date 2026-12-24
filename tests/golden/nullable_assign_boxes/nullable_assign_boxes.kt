// P-478: `x!!` assigned to a nullable variable, property, field or element is boxed
enum class Color { RED, GREEN }

@JvmInline
value class Id(val n: Int)

class Holder {
    var i: Int? = null
    var s: String? = null
    var c: Color? = null
    var id: Id? = null
}

var top: Int? = null

fun maybe(n: Int): Int? = if (n > 0) n else null

fun take(n: Int?) = println(n)

fun back(m: Map<String, Int>): Int? = m["b"]!!

fun main() {
    val ints = mapOf("a" to 1, "b" to 2)
    val strings = mapOf("a" to "x", "b" to "y")
    val colors = mapOf("a" to Color.RED, "b" to Color.GREEN)
    val ids = mapOf("a" to Id(7), "b" to Id(8))

    var i = ints["a"]
    i = ints["b"]!!
    var s = strings["a"]
    s = strings["b"]!!
    var c = colors["a"]
    c = colors["b"]!!
    var id = ids["a"]
    id = ids["b"]!!
    println("$i $s $c ${id?.n}")

    val h = Holder()
    h.i = ints["b"]!!
    h.s = strings["b"]!!
    h.c = colors["b"]!!
    h.id = ids["b"]!!
    println("${h.i} ${h.s} ${h.c} ${h.id?.n}")
    top = ints["b"]!!
    println(top)

    val arr = arrayOfNulls<Int>(2)
    val list = listOf<Int?>(3, null)
    arr[0] = list[0]!!
    arr[1] = maybe(5)!!
    println("${arr[0]} ${arr[1]}")
    val boxes = mutableListOf<Int?>(null)
    boxes[0] = ints["a"]!!
    boxes.add(ints["b"]!!)
    println(boxes)

    i = maybe(9)!!
    println(i)
    val x: Int? = maybe(4)
    if (x != null) i = x
    println(i)
    i = x!!
    println(i)

    val flag = ints.size > 1
    i = if (flag) ints["a"]!! else null
    println(i)
    i = when {
        flag -> ints["b"]!!
        else -> null
    }
    println(i)
    i = x ?: ints["a"]!!
    println(i)
    i = try {
        ints["a"]!!
    } catch (e: NullPointerException) {
        null
    }
    println(i)
    take(ints["b"]!!)
    println(back(ints))
}
