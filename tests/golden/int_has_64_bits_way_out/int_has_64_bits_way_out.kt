// P-794: what the messages of the golden `int_has_64_bits` say to write gives the numbers of the JVM, and no warning
const val THIRTY_THREE = 33
private const val FNV_PRIME = 16777619

fun hash(s: String): Int {
    var h = 0
    for (c in s) h = (h * 31 + c.code) shl 32 shr 32
    return h
}

fun fnv(s: String): Int {
    var h = -2128831035
    for (c in s) {
        h = h xor c.code
        h = (h * FNV_PRIME) shl 32 shr 32
    }
    return h
}

fun djb2(s: String): Int {
    var h = 5381
    s.forEach { h = ((h shl 5) + h + it.code) shl 32 shr 32 }
    return h
}

fun folded(s: String) = s.fold(7) { h, c -> (31 * h + c.code) shl 32 shr 32 }

class Random(var seed: Int) {
    fun next(): Int {
        seed = (seed * 1103515245 + 12345) shl 32 shr 32
        return seed
    }

    fun shifted(): Int {
        seed = (seed xor (seed shl 13)) shl 32 shr 32
        seed = (seed xor (seed shl 32 ushr 49)) shl 32 shr 32
        seed = (seed xor (seed shl 5)) shl 32 shr 32
        return seed
    }
}

fun spread(h: Int) = (h xor (h shl 32 ushr 48)) shl 32 shr 32

fun bucket(h: Int) = ((h * -1640531527) shl 32 ushr 32) ushr 28

fun rotate(x: Int) = ((x shl 13) or (x shl 32 ushr 51)) shl 32 shr 32

fun rotate(x: Int, n: Int) = ((x shl 32 ushr 32 ushr n) or (x shl (32 - n))) shl 32 shr 32

fun hashOf(v: Long) = (v xor (v ushr 32)).toInt() shl 32 shr 32

fun inSums(x: Int, v: Long) = (((x xor (x shl 13)) shl 32 shr 32) + 1) + 2 * ((v xor (v ushr 32)).toInt() shl 32 shr 32) + (x * 1103515245 shl 32 shr 32)

/** MurmurHash3 with 32 bits, each step as the messages say. */
fun murmur(words: List<Int>, seed: Int): Int {
    var h = seed
    for (w in words) {
        var k = w
        k = (k * 0xcc9e2d51.toInt()) shl 32 shr 32
        k = ((k shl 15) or (k shl 32 ushr 49)) shl 32 shr 32
        k = (k * 0x1b873593) shl 32 shr 32
        h = h xor k
        h = ((h shl 13) or (h shl 32 ushr 51)) shl 32 shr 32
        h = h * 5 + 0xe6546b64.toInt()
    }
    h = h xor (words.size * 4)
    h = (h xor (h shl 32 ushr 48)) shl 32 shr 32
    h = (h * 0x85ebca6b.toInt()) shl 32 shr 32
    h = (h xor (h shl 32 ushr 45)) shl 32 shr 32
    h = (h * 0xc2b2ae35.toInt()) shl 32 shr 32
    return (h xor (h shl 32 ushr 48)) shl 32 shr 32
}

fun supplemental(x: Int): Int {
    var h = x
    h = (h xor ((h shl 32 ushr 52) xor (h shl 32 ushr 44))) shl 32 shr 32
    return (h xor (h shl 32 ushr 39) xor (h shl 32 ushr 36)) shl 32 shr 32
}

fun main() {
    for (s in listOf("", "a", "hello", "hello world, hello", "zzzzzzzzzzzzzzzzzzzzzzzz")) println("${hash(s)} ${hash(s) == s.hashCode()} ${fnv(s)} ${djb2(s)} ${folded(s)}")
    for (seed in listOf(1, 42, -7, 2147483647)) {
        val r = Random(seed)
        println(List(6) { r.next() })
        println(List(6) { r.shifted() })
        println(murmur(List(9) { r.next() }, seed))
    }
    for (x in listOf(0, 1, -1, -5, 123456789, -2147483647)) println("${spread(x)} ${bucket(x)} ${rotate(x)} ${rotate(x, 7)} ${rotate(x, 31)} ${hashOf(x.toLong())} ${hashOf(x * 987654321987L)} ${inSums(x % 1000, x * 7L) shl 32 shr 32} ${supplemental(x)}")
    println("${1L shl 33} ${THIRTY_THREE.toLong() shl 40} ${-1L ushr 32}")
}
