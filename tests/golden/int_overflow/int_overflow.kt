// D1: Int is a 64-bit Go int. Arithmetic wraps at 2^63, not at 2^31.
fun main() {
    val big = 2147483647
    println(big + 1)
    println(big * big)
    val k = 100000
    println(k * k)
    println(1 shl 40)
    var p = 1
    var i = 0
    while (i < 62) {
        p = p * 2
        i++
    }
    println(p)
    p = p * 2
    println(p)
    p = p - 1
    println(p)
    var m: Long = 9223372036854775807
    m = m + 1
    println(m)
    println(3000000000L.toInt())
}
