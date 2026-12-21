// P-427: `for (v in a)`, withIndex() and indices over every primitive array and Array<T>.
fun main() {
    val bytes = byteArrayOf(1, 2, 3)
    var bsum = 0
    for (b in bytes) bsum += b
    println(bsum)

    val shorts = shortArrayOf(10, 20)
    var ssum = 0
    for (s in shorts) ssum += s
    println(ssum)

    val ints = intArrayOf(1, 2, 3, 4)
    var isum = 0
    for (i in ints) isum += i
    println(isum)

    val longs = longArrayOf(1L, 2L, 3000000000L)
    var lsum = 0L
    for (l in longs) lsum += l
    println(lsum)

    val floats = floatArrayOf(1.5f, 2.5f)
    var fsum = 0f
    for (f in floats) fsum += f
    println(fsum)

    val doubles = doubleArrayOf(0.5, 0.25)
    var dsum = 0.0
    for (d in doubles) dsum += d
    println(dsum)

    val chars = charArrayOf('a', 'b', 'b')
    var bees = 0
    for (c in chars) if (c == 'b') bees++
    println(bees)

    val bools = booleanArrayOf(true, false, true)
    var trues = 0
    for (b in bools) if (b) trues++
    println(trues)

    val names = arrayOf("x", "y")
    for (n in names) print(n)
    println()

    for ((i, f) in floats.withIndex()) println("$i $f")
    for ((i, d) in doubles.withIndex()) println("$i $d")
    for ((i, b) in bools.withIndex()) if (b) println(i)
    for ((i, s) in shorts.withIndex()) println("$i $s")
    for ((i, c) in chars.withIndex()) if (c == 'b') println(i)

    for (i in doubles.indices) print(i)
    println()
    for (i in bools.indices) print(i)
    println()
    for (i in names.indices) print(names[i])
    println()
}
