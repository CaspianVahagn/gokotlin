// P-818: the entry code of a `tailrec` function that Go may call (here: named by a reference) runs once, before the loop, where no round gives the parameter a value that needs it again
fun text(xs: List<Int>?): String = if (xs == null) "null" else "$xs"
fun text(m: Map<String, Int>?): String = if (m == null) "null" else "$m"

tailrec fun find(xs: List<Int>, wanted: Int, low: Int, high: Int): Int {
    if (low > high) return -1
    val mid = (low + high) / 2
    if (xs[mid] == wanted) return mid
    return if (xs[mid] < wanted) find(xs, wanted, mid + 1, high) else find(xs, wanted, low, mid - 1)
}
// a list or map that the round makes
tailrec fun dropped(xs: List<Int>, n: Int): String = if (n == 0) text(xs) else dropped(xs.drop(1), n - 1)
tailrec fun part(xs: List<Int>, n: Int): String = if (n == 0) text(xs) else part(xs.subList(1, xs.size), n - 1)
tailrec fun literal(xs: List<Int>, n: Int): String = if (n == 0) text(xs) else if (n == 1) literal(emptyList(), 0) else literal(listOf(n), n - 1)
tailrec fun counted(m: Map<String, Int>, n: Int): String = if (n == 0) text(m) else counted(m + ("k$n" to n), n - 1)
// another parameter, which has the test itself
tailrec fun swapped(xs: List<Int>, ys: List<Int>, n: Int): String = if (n == 0) text(xs) + text(ys) else swapped(ys, xs, n - 1)
// a closure keeps the parameter: the variable of the first round has the value after the test
tailrec fun kept(xs: List<Int>, n: Int, out: MutableList<() -> String>) { out += { text(xs) + n }; if (n > 0) kept(xs.drop(1), n - 1, out) }
// the loop has a label
tailrec fun labelled(xs: List<Int>, n: Int): String { for (i in 0..n) { if (i == 1) return labelled(xs, n - 1) }; return text(xs) }
// not once: an empty vararg is nil, and `fewer(n - 1)` gives none; `more` gives two
tailrec fun fewer(n: Int, vararg xs: Int): Boolean { val a: IntArray? = xs; return if (n == 0) a == null else fewer(n - 1) }
tailrec fun more(n: Int, vararg xs: Int): Boolean { val a: IntArray? = xs; return if (n == 0) a == null else more(n - 1, 1, 2) }

// the box of a nullable value is opened once when each round compares the same, else in each round
class Rounds(var left: Int) {
    override fun hashCode() = 1
    tailrec override fun equals(other: Any?): Boolean { if (left-- > 0) return equals(other); return other is Int && other == 3 }
}
class Texts(val id: Int) {
    override fun hashCode() = 1
    tailrec override fun equals(other: Any?): Boolean { if (other is String) return equals(other.toIntOrNull()); return other is Int && other == id }
}

fun main() {
    val search: (List<Int>, Int, Int, Int) -> Int = ::find
    println("${search(listOf(1, 3, 5, 7, 9), 7, 0, 4)} ${search(emptyList(), 7, 0, -1)}")
    val rounds: List<(List<Int>, Int) -> String> = listOf(::dropped, ::part, ::literal, ::labelled)
    println(rounds.map { f -> f(listOf(1, 2, 3), 2) + f(emptyList(), 0) + f(listOf(4), 1) })
    val c: (Map<String, Int>, Int) -> String = ::counted
    println(c(mapOf("a" to 1), 1) + c(emptyMap(), 0))
    val s: (List<Int>, List<Int>, Int) -> String = ::swapped
    println(s(listOf(1), emptyList(), 3))
    val out = ArrayList<() -> String>()
    val k: (List<Int>, Int, MutableList<() -> String>) -> Unit = ::kept
    k(listOf(1, 2), 2, out)
    println(out.map { it() })
    println("${fewer(0)} ${fewer(2, 1)} ${more(0)} ${more(2)}")
    val three: Int? = 3
    println("${listOf<Any?>(three).contains(Rounds(2))} ${Rounds(2).equals(three as Any?)} ${Rounds(2).equals(4)} ${Texts(3).equals("3")} ${Texts(3).equals("x")} ${Texts(3).equals(three)}")
}
