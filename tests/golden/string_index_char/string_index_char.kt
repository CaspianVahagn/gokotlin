// ADR-0020: s[i] is the Char (code point) that starts at byte index i.
val String.firstChar get() = this[0]

fun kind(s: String): String = when (s[0]) {
    'a' -> "a"
    'é' -> "e-acute"
    else -> "other"
}

fun main() {
    val s = "héllo"
    println(s[0])
    println(s[1])
    println(s[1] == 'é')
    println(s[3] == 'l')
    println(s[0].code)
    println(s[1].code)
    println(s[2].code) // a continuation byte is U+FFFD
    println(s.firstChar)
    println(kind("abc"))
    println(kind("éa"))
    println(kind("zz"))
    var vowels = 0
    for (i in 0 until s.length) {
        if (s[i] == 'o') vowels++
    }
    println(vowels)
    try {
        println(s[10])
    } catch (e: IndexOutOfBoundsException) {
        println("caught")
    }
}
