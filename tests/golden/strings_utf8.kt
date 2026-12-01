fun main() {
    // D7: length and indexing count bytes; runeCount and runes count code points
    val s = "héllo"
    println(s.length)
    println(s.runeCount())
    println(s.runes().size)
    println(s.bytes().size)
    println(s[0])
    println(s[1])
    println(s.substring(0, 1))
    println(s.indexOf('l'))
    println(s.reversed())
    println(s.first())
    println(s.last())
    var count = 0
    for (c in s) {
        count += 1
    }
    println(count)
}
