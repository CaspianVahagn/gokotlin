// P-423: `compareTo` as a value has the sign of `<` and `sorted()` (code point order); BMP pairs keep the JVM's values
fun main() {
    val bmp = "\uFFFF"
    val emoji = "\uD83D\uDE00"
    val c = bmp.compareTo(emoji)
    println(c < 0)
    println(c)
    println(bmp < emoji)
    println(listOf(emoji, bmp, "a").sorted() == listOf("a", bmp, emoji))
    println(listOf(emoji, bmp, "a").sortedWith(compareBy { it }) == listOf("a", bmp, emoji))
    println("a".compareTo("c"))
    println("ab".compareTo("a"))
    println("a".compareTo("ab"))
    println("abc".compareTo("abc"))
    println("é".compareTo("e"))
    println("a\uD83D\uDE00".compareTo("a"))
    println("x\uD83D\uDE00".compareTo("x\uD83D\uDE01"))
}
