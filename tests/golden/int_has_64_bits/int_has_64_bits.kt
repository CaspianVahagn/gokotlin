// P-794: code that needs the overflow of a 32-bit Int gives a warning; what looks like it and is meant as it is does not. The numbers are those of 64 bits, not of the JVM
const val THIRTY_THREE = 33
private const val FNV_PRIME = 16777619

// ---- reported

fun hash(s: String): Int {
    var h = 0
    for (c in s) h = h * 31 + c.code
    return h
}

fun fnv(s: String): Int {
    var h = 0x811C9DC5.toInt()
    for (c in s) {
        h = h xor c.code
        h *= FNV_PRIME
    }
    return h
}

fun djb2(s: String): Int {
    var h = 5381
    s.forEach { h = (h shl 5) + h + it.code }
    return h
}

fun folded(s: String) = s.fold(7) { h, c -> 31 * h + c.code }

class Random(var seed: Int) {
    fun next(): Int {
        seed = seed * 1103515245 + 12345
        return seed
    }

    fun shifted(): Int {
        seed = seed xor (seed shl 13)
        seed = seed xor (seed ushr 17)
        seed = seed xor (seed shl 5)
        return seed
    }
}

class Digest {
    var sum = 17
    fun add(x: Int) { sum = sum * 37 + x }
}

fun spread(h: Int) = h xor (h ushr 16)

fun bucket(h: Int) = (h * -1640531527) ushr 28

fun rotate(x: Int) = (x shl 13) or (x ushr 19)

fun rotate(x: Int, n: Int) = (x ushr n) or (x shl (32 - n))

fun hashOf(v: Long) = (v xor (v ushr 32)).toInt()

fun inSums(x: Int, v: Long) = ((x xor (x shl 13)) + 1) + 2 * (v xor (v ushr 32)).toInt() + x * 1103515245

/** The JVM has 32 bits in each step. */
fun murmur(words: List<Int>, seed: Int): Int {
    var h = seed
    for (w in words) {
        var k = w
        k *= 0xcc9e2d51.toInt()
        k = (k shl 15) or (k ushr 17)
        k *= 0x1b873593
        h = h xor k
        h = (h shl 13) or (h ushr 19)
        h = h * 5 + 0xe6546b64.toInt()
    }
    h = h xor (words.size * 4)
    h = h xor (h ushr 16)
    h *= 0x85ebca6b.toInt()
    h = h xor (h ushr 13)
    h *= 0xc2b2ae35.toInt()
    return h xor (h ushr 16)
}

fun supplemental(x: Int): Int {
    var h = x
    h = h xor ((h ushr 20) xor (h ushr 12))
    return h xor (h ushr 7) xor (h ushr 4)
}

fun shifts() = listOf(1 shl 33, 1 shl THIRTY_THREE, THIRTY_THREE shl 40, -1 ushr 32)

// ---- silent: meant as it is, or the same number on the JVM

fun factorial(n: Int): Int {
    var r = 1
    for (i in 1..n) r *= i
    return r
}

fun power(b: Int, n: Int): Int {
    var r = 1
    repeat(n) { r *= b }
    return r
}

fun digits(s: String): Int {
    var n = 0
    for (c in s) n = n * 10 + (c - '0')
    return n
}

fun base85(xs: List<Int>) = xs.fold(0) { n, x -> n * 85 + x }

fun weights(xs: List<Int>) = xs.fold(0) { sum, x -> sum + x * 31 }

fun rabinKarp(s: String): Int {
    var h = 0
    for (c in s) h = (h * 31 + c.code) % 1_000_000_007
    for (c in s) {
        h = h * 31 + c.code
        h %= 1_000_000_007
    }
    return h
}

fun masked(seed: Int) = (seed * 1103515245 + 12345) and 0x7fffffff

fun interest(start: Int): Int {
    var x = start
    for (i in 1..3) x = x * 103 / 100
    return x
}

fun gray(n: Int) = n xor (n ushr 1)

fun key(a: Int, b: Int) = (a shl 32) or b

fun lowHalf(key: Int) = key shl 32 shr 32

fun bit(n: Int) = 1 shl n

const val SIZE = 4 * 1024 * 1024 * 1024

class Point(val x: Int, val y: Int, val tags: List<String>) {
    override fun equals(other: Any?) = other is Point && x == other.x && y == other.y && tags == other.tags
    override fun hashCode(): Int {
        var h = 31 * x + y
        for (t in tags) h = 31 * h + t.length
        return h xor (h ushr 16)
    }
}

@Suppress("INT_HAS_64_BITS")
fun quiet(s: String): Int {
    var h = 0
    for (c in s) h = h * 31 + c.code
    return h + (1 shl 33)
}

fun main() {
    println("${hash("hello world, hello")} ${fnv("hello")} ${djb2("hello world")} ${folded("hello world")}")
    val r = Random(42)
    println("${r.next()} ${r.shifted()} ${Digest().also { d -> repeat(9) { d.add(it) } }.sum}")
    println("${spread(-5)} ${bucket(77)} ${rotate(-5)} ${rotate(-5, 7)} ${hashOf(-5L)} ${inSums(-5, 7L)} ${murmur(listOf(1, 2, 3), 9)} ${supplemental(-7)} ${shifts()}")
    println("${factorial(20)} ${power(3, 30)} ${digits("12345678901")} ${base85(listOf(84, 84, 84, 84, 84))} ${weights(listOf(1, 2))}")
    println("${rabinKarp("hello world")} ${masked(42)} ${interest(100)} ${gray(6)} ${key(1, 2)} ${lowHalf(key(1, 2))} ${bit(40)} $SIZE")
    println("${Point(1, 2, listOf("a")).hashCode()} ${quiet("ab")}")
}
