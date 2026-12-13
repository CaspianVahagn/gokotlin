// P-257 (Q615, Q620): String.startsWith(prefix, startIndex) and StringBuilder isEmpty / isNotEmpty / clear / setLength
fun at(text: String, word: String, index: Int): Boolean = text.startsWith(word, index)

fun main() {
    // startsWith at 0, in the middle, at the end, past the end, negative
    val s = "hello world"
    println(s.startsWith("hello", 0))
    println(s.startsWith("world", 6))
    println(s.startsWith("world", 5))
    println(s.startsWith("", 11))
    println(s.startsWith("", 12))
    println(s.startsWith("d", 11))
    println(s.startsWith("h", -1))
    println(at(s, "", -1))
    println("".startsWith("", 0))
    // byte indices: "é" is two bytes, so "llo" starts at 3
    val u = "héllo"
    println(u.startsWith("llo", 3))
    println(u.startsWith("llo", 2))
    println(u.startsWith("é", 1))
    // isEmpty / isNotEmpty: new, after appends, after clear
    val sb = StringBuilder()
    println(sb.isEmpty())
    println(sb.isNotEmpty())
    sb.append("ab")
    sb.append('é')
    println(sb.isEmpty())
    println(sb.isNotEmpty())
    sb.clear()
    println(sb.isEmpty())
    println("[" + sb.toString() + "]")
    sb.append("again")
    println(sb.toString())
    sb.setLength(0)
    println(sb.isNotEmpty())
    println("[" + sb.toString() + "]")
    sb.append("x")
    println(sb.toString())
    StringBuilder("seed").clear()

    // a builder reused per item, emptied by clear()
    val items = ArrayList<String>()
    val cur = StringBuilder()
    for (c in "a,bc,,d") {
        if (c == ',') {
            if (cur.isNotEmpty()) items.add(cur.toString())
            cur.clear()
        } else {
            cur.append(c)
        }
    }
    if (!cur.isEmpty()) items.add(cur.toString())
    println(items)

    // setLength: shorter keeps the first bytes, longer pads with '\u0000', negative throws
    val t = StringBuilder("abcdef")
    t.setLength(3)
    println(t.toString())
    t.setLength(5)
    println(t.toString().length)
    println(t.toString().replace("\u0000", "0"))
    try {
        t.setLength(-1)
    } catch (e: IndexOutOfBoundsException) {
        println("setLength(-1): IndexOutOfBoundsException")
    }
}
