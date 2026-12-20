// P-245: a Kotlin name is renamed in Go only on a real clash in its top-level declaration

// no `bytes` import anywhere in the file: the parameter keeps its name
fun checksum(bytes: ByteArray): Int {
    var total = 0
    for (b in bytes) total += b
    return total
}

// a local named like a predeclared function that the declaration does not call
fun copyOf(xs: List<Int>): List<Int> {
    val copy = xs.toMutableList()
    copy.add(4)
    return copy
}

// `len(xs)` is in the same function: the local is `len_`
fun count(xs: IntArray): Int {
    val len = xs.size
    return len + 1
}

// `strings.Repeat` is in the same function: the parameter is `strings_`
fun shout(strings: Int, word: String): String = word.repeat(strings)

// a local named like a package function: renamed only where that function is called
private fun sum(xs: IntArray): Int {
    var acc = 0
    for (x in xs) acc += x
    return acc
}

fun shadow(xs: IntArray): Int {
    val sum = sum(xs)
    return sum + 1
}

fun noShadow(xs: IntArray): Int {
    val sum = xs.size * 2
    return sum
}

// a constructor parameter named like the receiver of the methods of its class
class Sq(val s: Int) {
    fun area(): Int = s * s
}

// a method parameter named like the class initial: the receiver gives way (`b_`, P-410), the parameter keeps `b`
class Box(val side: Int) {
    fun grow(b: Int): Int = side + b
}

// the predeclared values are always escaped
fun nilName(): Int {
    val nil = 3
    return nil
}

// `any` is the type of the local: `any_`
fun anyName(): String {
    val any: Any = 5
    return any.toString()
}

// shadowing in a lambda keeps one name for one Kotlin name
fun lambdas(xs: List<Int>): Int {
    val time = 2
    return xs.map { time -> time * 3 }.sum() + time
}

fun main() {
    println(checksum("abc".encodeToByteArray()))
    println(copyOf(listOf(1, 2, 3)))
    println(count(intArrayOf(1, 2)))
    println(shout(3, "ab"))
    println(shadow(intArrayOf(1, 2, 3)))
    println(noShadow(intArrayOf(1, 2, 3)))
    println(Sq(3).area())
    println(Box(2).grow(5))
    println(nilName())
    println(anyName())
    println(lambdas(listOf(1, 2)))
}
