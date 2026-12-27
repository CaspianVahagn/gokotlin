// P-673: the range of a match or a group that may be null, `m?.range`, at its use
fun ofMatch(m: MatchResult?) {
    println(m?.range?.first)
    println(m?.range?.last ?: -1)
    println("${m?.range}")
    println(m?.range?.contains(2))
    for (i in m?.range ?: return) print(i)
    println()
}

fun find(s: String) {
    println(Regex("b+").find(s)?.range)
    for (i in Regex("b+").find(s)?.range ?: return) println(i)
}

fun ofGroup(s: String) {
    val m = Regex("a(b+)?").find(s)
    println(m?.groups?.get(1)?.range?.first)
    println(m?.groups?.get(1)?.range)
    println(m?.groups?.get(1)?.range?.map { it * 10 })
}

/** The smart cast needs no temporary. */
fun smartCast(m: MatchResult?, s: String) {
    if (m == null) return println("no match")
    println("${m.range} ${s.substring(m.range)}")
    for (i in m.range) print(i)
    println()
}

fun main() {
    ofMatch(Regex("b+").find("abbc"))
    ofMatch(null)
    find("aabb")
    find("xyz")
    ofGroup("abb")
    ofGroup("ac")
    ofGroup("x")
    smartCast(Regex("b+").find("abbc"), "abbc")
    smartCast(null, "")
}
