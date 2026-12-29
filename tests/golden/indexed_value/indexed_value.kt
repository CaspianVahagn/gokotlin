// P-812: `IndexedValue(index, value)` made by the program: the constructor, `toString`, `equals`, `hashCode`, `copy`, destructuring, and as a value that is stored or passed on.

interface Shape {
    val side: Int
}

data class Square(override val side: Int) : Shape

class Plain(val n: Int)

data class Best(val at: IndexedValue<String>, val other: IndexedValue<Square>?)

class Cell<T>(var held: IndexedValue<T>) {
    fun next(value: T) = IndexedValue(held.index + 1, value)
}

fun <T> pack(i: Int, x: T): IndexedValue<T> = IndexedValue(i, x)

fun <T> same(x: T, y: T): Boolean = IndexedValue(1, x) == IndexedValue(1, y)

fun side(w: IndexedValue<Shape>): Int = w.value.side

fun sideOrNull(w: IndexedValue<Shape>?): Int? = w?.value?.side

fun sides(ws: Iterable<IndexedValue<Shape>>): Int = ws.sumOf { it.value.side * 10 + it.index }

fun count(w: IndexedValue<List<Shape>>): Int = w.value.size

fun text(w: IndexedValue<Any?>): String = "${w.index}/${w.value}"

fun evenOrNull(n: Int): IndexedValue<Int>? = if (n % 2 == 0) IndexedValue(n, n * n) else null

fun loud(n: Int): Int {
    print("<$n>")
    return n
}

fun members() {
    val a = IndexedValue(3, "a")
    println("$a ${a.index} ${a.value} ${a.toString().length}")
    println("${a == IndexedValue(3, "a")} ${a != IndexedValue(3, "a")} ${a == IndexedValue(3, "b")} ${a == IndexedValue(4, "a")} ${a.equals(IndexedValue(3, "a"))}")
    println("${same(1, 1)} ${same(Square(1), Square(1))} ${same(Plain(1), Plain(1))} ${same(listOf(1), listOf(1))} ${same(0.0, -0.0)} ${same(Double.NaN, Double.NaN)} ${same(null, null)} ${same<Int?>(1, null)}")
    println("${a.hashCode()} ${IndexedValue(-1, 5L).hashCode()} ${IndexedValue(2, Square(9)).hashCode()} ${IndexedValue(1 shl 20, null).hashCode()} ${IndexedValue(2, listOf(1, 2)).hashCode()}")
    println("${a.copy()} ${a.copy(index = 9)} ${a.copy(value = "z")}")
    val (i, v) = a
    val (value, index) = IndexedValue(5, Square(6))
    println("$i $v $value $index")
    println(IndexedValue(value = loud(2), index = loud(1)))
    println("${pack(1, null as String?)} ${pack<List<Int>?>(1, null)} ${pack(1, 2.0)} ${pack(1, 'c')} ${pack(1, 1 to 2)} ${pack(1, Unit)}")
}

fun stored() {
    val xs = listOf("a", "b")
    println(xs.withIndex().toList() == listOf(IndexedValue(0, "a"), IndexedValue(1, "b")))
    println("${xs.withIndex().first() == IndexedValue(0, "a")} ${IndexedValue(1, "b") in xs.withIndex()} ${listOf(Square(1), Square(2)).withIndex().indexOf(IndexedValue(1, Square(2)))}")
    val list = mutableListOf(IndexedValue(2, "x"))
    list.add(IndexedValue(1, "y"))
    println("${list.sortedBy { it.index }} ${list.maxByOrNull { it.index }}")
    list.remove(IndexedValue(1, "y"))
    println(list)
    val byName = mapOf("k" to IndexedValue(1, 1))
    println("$byName ${byName["k"] == IndexedValue(1, 1)} ${byName["q"]?.value}")
    val best = Best(IndexedValue(3, "a"), IndexedValue(1, Square(1)))
    println("$best ${best == Best(IndexedValue(3, "a"), IndexedValue(1, Square(1)))} ${best == best.copy(other = null)} ${best.hashCode()} ${best.copy(other = null).hashCode()}")
    val cell = Cell(IndexedValue(1, "c"))
    cell.held = cell.next("d")
    println("${cell.held} ${cell.next("e")}")
    val any: Any = IndexedValue(3, "a")
    println("$any ${any == IndexedValue(3, "a")} ${any.hashCode()}")
    println("${evenOrNull(2)} ${evenOrNull(3)} ${evenOrNull(3)?.value} ${evenOrNull(2) == IndexedValue(2, 4)} ${evenOrNull(3) == IndexedValue(2, 4)} ${evenOrNull(4)!!.copy(value = 0)}")
    println(xs.mapIndexed(::IndexedValue))
    println(listOf(3, 9, 4).withIndex().fold(IndexedValue(-1, 0)) { a, b -> if (b.value > a.value) b else a })
}

/** `IndexedValue<out T>`: one of a narrower type goes where a wider one is expected. */
fun widened() {
    val square = IndexedValue(4, Square(5))
    println("${side(square)} ${side(IndexedValue(1, Square(2)))} ${text(square)} ${text(IndexedValue(1, 2))} ${text(IndexedValue(1, null))}")
    println("${sideOrNull(square)} ${sideOrNull(IndexedValue(1, Square(2)))} ${sideOrNull(null)} ${sideOrNull(listOf(Square(8)).withIndex().firstOrNull())}")
    val shape: IndexedValue<Shape> = square
    println("$shape ${shape == square} ${side(shape)}")
    println("${sides(listOf(Square(1), Square(2)).withIndex())} ${sides(arrayOf(Square(1), Square(2)).withIndex())} ${sides(setOf(Square(3)).withIndex())} ${sides(listOf(square))}")
    val mixed: List<IndexedValue<Any>> = listOf(IndexedValue(1, "s"), IndexedValue(2, 3L))
    println("$mixed ${mixed[1] == IndexedValue(2, 3L)} ${mixed[1] == IndexedValue(2, 3)}")
    var last: IndexedValue<Any> = IndexedValue(1, 1)
    last = IndexedValue(2, "text")
    println("${last.value.length} $last")
    println(count(IndexedValue(1, listOf(Square(1)))))
    val squares = IndexedValue(1, listOf(Square(1), Square(2)))
    println(count(IndexedValue<List<Shape>>(squares.index, squares.value)))
}

fun main() {
    members()
    stored()
    widened()
}
