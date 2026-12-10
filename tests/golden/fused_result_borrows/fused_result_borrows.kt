// P-147: a fused map/filter result that only goes to a constructor, a field or a `List?` is a bare slice.
class StageNode(val name: String, val items: List<Int>, val final: Boolean)

fun f(x: Int): Int = x * 3

// constructor argument
fun stage(xs: List<Int>): StageNode = StageNode("x", xs.map { f(it) }, true)

// class property initialiser (an IrSetField in the constructor)
class Library(val books: List<String>) {
    val longTitles: List<String> = books.filter { it.length > 3 }.map { it.uppercase() }
}

// a nullable read-only local
fun evens(xs: List<Int>): Int {
    val filtered: List<Int>? = xs.filter { it % 2 == 0 }.map { it + 1 }
    return filtered?.size ?: -1
}

// negative: a MutableList constructor parameter keeps the list shared, boxed
class Holder(val items: MutableList<Int>)

fun shared(xs: List<Int>): Holder {
    val result = mutableListOf<Int>()
    for (x in xs) if (x > 1) result.add(f(x))
    val h = Holder(result)
    result.add(100)
    return h
}

// negative: a MutableList field keeps the list shared, boxed
class Bag {
    val items: MutableList<Int> = mutableListOf()
}

fun sharedField(xs: List<Int>): Bag {
    val result = mutableListOf<Int>()
    for (x in xs) result.add(x)
    val bag = Bag()
    bag.items.addAll(result)
    result.add(7)
    return bag
}

class Keeper {
    var kept: MutableList<Int> = mutableListOf()
}

fun sharedSet(xs: List<Int>): Keeper {
    val result = mutableListOf<Int>()
    for (x in xs) result.add(x + 1)
    val k = Keeper()
    k.kept = result
    result.add(9)
    return k
}

fun main() {
    val n = stage(listOf(1, 2, 3))
    println("${n.name} ${n.items} ${n.final}")
    println(Library(listOf("go", "kotlin", "zig", "rust")).longTitles)
    println(evens(listOf(1, 2, 3, 4)))
    println(shared(listOf(1, 2, 3)).items)
    println(sharedField(listOf(1, 2)).items)
    println(sharedSet(listOf(1, 2)).kept)
}
