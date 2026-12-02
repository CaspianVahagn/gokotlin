fun widths() {
    val i = 7
    val l: Long = i.toLong() * 2
    val s: Short = 300.toShort()
    val b: Byte = 100.toByte()
    val f: Float = 2.5f
    val d: Double = 7.5
    val big = 3000000000L
    println(l)
    println(s)
    println(b)
    println(f)
    println(d)
    println(big)
    println(b + b)
    println(s * 2)
    println(i.toLong() + big)
    println(i + big)
    println(f * 3)
    println(d + i)
    println(f.toDouble() * 3)
}

fun division() {
    println(7 / 2)
    println(-7 % 3)
    val a = -7
    println(a / 2)
    println(a % 3)
    println(7.5 / 2)
    println(7.5 % 2)
    println(-7.5 % 2)
}

fun bits() {
    val x = 12
    println(1 shl 3)
    println(x shl 2)
    println(x shr 1)
    println(-x shr 1)
    println(-x ushr 60)
    println(x and 10)
    println(x or 3)
    println(x xor 5)
    println(x.inv())
    val y = -16L
    println(y shr 2)
    println(y ushr 60)
    println(1L shl x)
    println(-x)
    println(+x)
}

fun chars() {
    val c = 'a'
    val n = 3
    val up = c + 1
    val far = c + n
    println(c.code)
    println(up.code)
    println(far.code)
    println(('z' - 'a'))
    println((far - 1).code)
    println(c < 'b')
    println(c == 'a')
    println(n.toChar().code)
    println(97.toChar() == c)
}

fun counters() {
    var i = 0
    i++
    i++
    i--
    i += 5
    i -= 1
    i *= 3
    i /= 2
    i %= 4
    println(i)
    var d = 1.5
    d += 1
    d *= 3
    println(d)
    var l = 10L
    l++
    l += 5
    println(l)
    var c = 'a'
    c++
    println(c.code)
}

fun conversions() {
    val d = 3.99
    println(d.toInt())
    println((-d).toInt())
    println(3000000000L.toInt())
    println(65.toChar().code)
    val b: Byte = 127
    println(b.toInt() + 1)
    println(300.toByte())
    println(65536.toShort())
    println(5.toDouble() / 2)
    println(5.toFloat() / 2)
}

fun flags() {
    val t = true
    val f = false
    println(t and f)
    println(t or f)
    println(t xor f)
    println(!t)
    println(t && !f)
    println(t || f)
    println(1 < 2)
    println(2.5 >= 2.5)
    println(1L == 1L)
    println(3.toByte() < 4.toByte())
}

fun main() {
    widths()
    division()
    bits()
    chars()
    counters()
    conversions()
    flags()
}
