// Q81: lines() splits \r\n, \r and \n; trim / isBlank use Kotlin's whitespace set; padStart / padEnd count code points.
fun main() {
    println("a\r\nb\nc\rd".lines())
    println("a\r\n".lines())
    println("".lines().size)
    println("x\n\ny".lines().size)

    println("[" + "  hi 　".trim() + "]")
    println("[" + "  hi 　".trimStart() + "]")
    println("[" + "  hi 　".trimEnd() + "]")
    println(" \t ".isBlank())
    println(" a ".isBlank())
    println("   ".isNotBlank())
    println("a".isNotBlank())

    println("é".padStart(3, '*'))
    println("é".padEnd(3, '*'))
    println("7".padStart(3, '0'))
    println("7".padStart(3, 'é'))
    println("héllo".padStart(7, '.'))
}
