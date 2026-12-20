// P-415 (Q606, Q610, Q778): the stdlib gaps of the docs examples, one line of output per check

class Cell(val row: Int, val col: Int)

fun main() {
    // Q606: sortedBy / sortedByDescending on a Set
    val cells = setOf(Cell(2, 1), Cell(1, 5), Cell(1, 2))
    for (c in cells.sortedBy { it.row * 1000 + it.col }) println("${c.row},${c.col}")
    println(setOf(1, 3, 2).sortedByDescending { it })

    // Q610: String.replace(Char, Char), with and without ignoreCase
    println("a-b-c".replace('-', '+'))
    println("aAbB".replace('a', 'x'))
    println("aAbB".replace('a', 'x', ignoreCase = true))

    // Q610: replaceFirstChar with a Char and with a CharSequence result; the empty string stays empty
    println("hello".replaceFirstChar { it.uppercaseChar() })
    println("world".replaceFirstChar { it.toString().uppercase() })
    println("".replaceFirstChar { it.uppercaseChar() })
    // Q1046: the Char overload with the String-valued uppercase() / lowercase(); multi-byte first chars (the rest starts after the rune)
    println("hello".replaceFirstChar { it.uppercase() })
    println("élan".replaceFirstChar { it.uppercaseChar() })
    println("élan".replaceFirstChar { it.toString().uppercase() })
    println("ßx".replaceFirstChar { it.uppercase() })
    println("ßx".replaceFirstChar { it.uppercaseChar() })
    println('ß'.uppercase())
    println('A'.lowercase())
    println('İ'.lowercase())

    // Q610: String.toList()
    println("abc".toList())

    // Q610: destructuring of a List
    val (a, b) = "x,y".split(",")
    println(a + b)
    val (p, q, r, s4, t) = listOf(1, 2, 3, 4, 5)
    println(p + q + r + s4 + t)

    // Q610: Double.NaN, the infinities, the Double / Float limits
    println(Double.NaN)
    println(Double.POSITIVE_INFINITY)
    println(Double.NEGATIVE_INFINITY)
    println(Double.NaN.isNaN())
    println(Double.NaN == Double.NaN)
    println(Double.MIN_VALUE)
    println(Float.NaN)
    println(Float.NEGATIVE_INFINITY)

    // Q778: HashMap and HashSet with an initial capacity (a hint)
    val m = HashMap<String, Int>(16)
    m["a"] = 1
    println(m)
    val hs = HashSet<Int>(8)
    hs.add(4)
    println(hs)
}
