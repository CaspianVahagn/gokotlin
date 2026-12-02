class Leaf(val tag: String?, val size: Int?) {
    fun hello() {
        println("hello " + tag)
    }
}
class Mid(val leaf: Leaf?)
class Top(val mid: Mid?)

var calls = 0

fun top(t: Top?): Top? {
    calls++
    return t
}

fun tagOf(t: Top?): String = top(t)?.mid?.leaf?.tag ?: "none"

fun sizeOf(t: Top?): Int = t?.mid?.leaf?.size ?: -1

fun firstWord(s: String?): String {
    val w = s ?: return "empty"
    return w
}

fun mustHave(s: String?): String = s ?: throw Throwable("missing")

fun plusOne(n: Int?): Int {
    if (n != null) return n + 1
    return 0
}

enum class Level { LOW, HIGH }

fun parse(s: String): Level? = when (s) {
    "l" -> Level.LOW
    "h" -> Level.HIGH
    else -> null
}

fun lenPlus(s: String?): Int = s?.let { it.length + 1 } ?: 0

fun report(l: Leaf?) {
    val size = l?.size
    println("size " + size)
    println("tag ${l?.tag}")
}

fun greet(l: Leaf?) {
    l?.hello()
}

fun same(a: Int?, b: Int?): Boolean = a == b

fun biggest(xs: List<Int>): Int? {
    var best: Int? = null
    for (x in xs) {
        if (best == null || x > best) best = x
    }
    return best
}

fun half(d: Double?): Double? = if (d == null) null else d / 2

fun initial(s: String?): Char? = if (s == null || s.length == 0) null else s.first()

fun main() {
    val full = Top(Mid(Leaf("t", 3)))
    val hollow = Top(Mid(null))
    println(tagOf(full))
    println(tagOf(hollow))
    println(tagOf(null))
    println(calls)
    println(sizeOf(full))
    println(sizeOf(hollow))
    println(firstWord("hi"))
    println(firstWord(null))
    val n: Int? = 3
    println(n!! + 1)
    println(n == 3)
    println(n != 4)
    println(plusOne(n))
    println(plusOne(null))
    val m: Int? = null
    println(m == null)
    println(m ?: 7)
    var a: Int? = 5
    val b: Int? = a
    a = 6
    println(b)
    println(a)

    println(lenPlus("abc"))
    println(lenPlus(null))
    report(Leaf("x", 9))
    report(Leaf(null, null))
    report(null)
    println(parse("h"))
    println(parse("q"))
    println(parse("q") ?: Level.LOW)
    println(parse("l") == Level.LOW)
    println(parse("q") == Level.LOW)
    val xs: List<Int?> = listOf(1, null, 3)
    println(xs.size)
    println(xs.filterNotNull().sum())
    println(listOf(1, 2, 3, 4).mapNotNull { if (it % 2 == 0) it * 10 else null }.sum())
    val words = listOf("1", "x", "30")
    println(words.mapNotNull { it.toIntOrNull() }.sum())
    println("12".toIntOrNull())
    println("1x".toIntOrNull() ?: -1)
    println("2.5".toDoubleOrNull())
    println("z".toDoubleOrNull())
    val mm = mapOf("a" to 1, "b" to 0)
    println(mm["a"])
    println(mm["b"])
    println(mm["c"])
    println(mm["c"] ?: 42)
    println(mm["a"] == 1)
    val leaves = mapOf("p" to Leaf("pp", 1))
    println(leaves["p"]?.tag)
    println(leaves["q"]?.tag)
    val nums = listOf(3, 1, 2)
    println(nums.firstOrNull())
    println(emptyList<Int>().firstOrNull())
    println(nums.lastOrNull())
    println(nums.find { it > 1 })
    println(nums.find { it > 5 })
    println(nums.firstOrNull { it < 3 })
    println(nums.lastOrNull { it > 1 })
    println(nums.minOrNull())
    println(nums.maxOrNull())
    println(emptyList<Int>().maxOrNull())
    println(nums.minByOrNull { -it })
    println(nums.maxByOrNull { -it })
    println(nums.reduceOrNull { a, b -> a + b })
    println(emptyList<Int>().reduceOrNull { a, b -> a + b })
    greet(Leaf("g", 1))
    greet(null)
    println(same(3, 3))
    println(same(null, null))
    println(same(3, null))
    println(same(3, 4))
    println(biggest(listOf(2, 9, 4)))
    println(biggest(emptyList()))
    println(half(5.0))
    println(half(null))
    println(initial("kt"))
    println(initial(""))
    val l: Long? = 5L
    println(l)
}
