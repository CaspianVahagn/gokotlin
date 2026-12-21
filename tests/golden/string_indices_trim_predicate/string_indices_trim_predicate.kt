// String.indices, trim / trimStart / trimEnd with a predicate, lastIndexOf(Char, startIndex) (P-437, EV-017)
fun main() {
    val s = "abc"
    for (i in s.indices) {
        print(s[i])
    }
    println()
    for (i in "".indices) {
        println("never")
    }

    println("  \tab c  ".trim { it == ' ' || it == '\t' })
    println("xxhixx".trim { it == 'x' })
    println("xxhixx".trimStart { it == 'x' })
    println("xxhixx".trimEnd { it == 'x' })
    println("abc".trim { it == 'z' })
    println("zzz".trim { it == 'z' })
    println("".trim { true })
    println("123abc456".trim { it.isDigit() })
    println("..a.b..".trimEnd { it == '.' })
    println("ñañ".trim { it == 'ñ' })

    println("abcabc".lastIndexOf('b', 5))
    println("abcabc".lastIndexOf('b', 3))
    println("abcabc".lastIndexOf('b', 0))
    println("abcabc".lastIndexOf('b', -1))
    println("abcabc".lastIndexOf('b'))
}
