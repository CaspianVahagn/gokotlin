// P-495: an empty string is last found at `lastIndex` (-1 in an empty string), not at `length`; with a start index at that index, at most `length`.
fun main() {
    val e = ""
    val s = "a.b.c"
    println("abc".lastIndexOf(""))
    println("".lastIndexOf(""))
    println(s.lastIndexOf("."))
    println(s.lastIndexOf("x"))
    println(s.lastIndexOf(e))
    println(e.lastIndexOf(e))
    println(e.lastIndexOf("a"))
    println(s.lastIndexOf(e, 2))
    println(s.lastIndexOf(e, 9))
    println(s.lastIndexOf(e, -1))
    println(e.lastIndexOf(e, 0))
    println(s.lastIndexOf(".", 2))
    println(s.lastIndexOf(".", 9))
    println("abc".substringBeforeLast(""))
    println("abc".substringAfterLast("", "none"))
    println("[" + "".substringBeforeLast("", "none") + "]")
    println("[" + "".substringAfterLast("", "none") + "]")
    println(s.substringBeforeLast("."))
    println(s.substringAfterLast("."))
    println(s.substringBeforeLast(e))
    println("[" + s.substringAfterLast(e) + "]")
}
