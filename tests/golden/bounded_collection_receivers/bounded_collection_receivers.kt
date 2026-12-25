// P-497: a receiver whose type is a type parameter bounded by a list or a set walks that collection
fun <T, C : List<T>> present(xs: C): List<T> = xs.filter { it != null }

fun <C : Set<Int>> tens(xs: C): List<Int> = xs.map { it * 10 }

fun <C : MutableList<Int>> printed(xs: C): C {
    xs.forEach { print("$it ") }
    return xs
}

fun <C : Set<Int>, D : C> greatest(xs: D): Int = xs.max()

fun <C : List<Int>?> sum(xs: C): Int = xs?.sumOf { it } ?: -1

class Holder<C : Set<Int>>(val items: C) {
    fun total() = items.sum()

    fun some() = items.take(2).size
}

fun main() {
    println(present(listOf("a", null)))
    println(tens(setOf(1)))
    println(printed(mutableListOf(4, 5)).size)
    println(greatest(setOf(4, 2)))
    println("${sum(null)} ${sum(listOf(1, 2))}")
    println("${Holder(setOf(1, 2, 3)).total()} ${Holder(setOf(1, 2, 3)).some()}")
}
