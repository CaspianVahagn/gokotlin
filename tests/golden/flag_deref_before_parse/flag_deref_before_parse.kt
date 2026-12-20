import go.flag.*

// P-418 (Q775): `!!` of a flag pointer before parse() reads the default; the program runs without arguments, so every case prints its default
fun warned(): Int {
    // warned: the pointer is dereferenced at once, then parse() parses
    val n = int("n", 1, "n")!!
    val s = string("s", "x", "s")!!
    parse()
    return n + s.length
}

fun warnedViaLocal(): Int {
    val p = int("p", 2, "p")
    val n = p!!
    parse()
    return n + p
}

fun warnedSet(): Int {
    val fs = newFlagSet("fs", ContinueOnError)
    val n = fs.int("n", 3, "n")!!
    fs.parse(listOf())
    return n
}

fun fine(): Int {
    // not warned: !! after parse(), a kept Int?
    val a = int("a", 4, "a")
    val b = bool("b", true, "b")
    parse()
    return a!! + (if (b!!) 1 else 0)
}

fun noParse(): Int = int("c", 5, "c")!!

fun var1(): Int {
    // not warned: intVar writes through the pointer
    var x = 0
    intVar(x, "x", 6, "x")
    val y = x
    parse()
    return y + x
}

fun branches(flagOn: Boolean): Int {
    // not warned: not straight-line
    if (flagOn) {
        val z = int("z", 7, "z")!!
        parse()
        return z
    }
    return 0
}

fun otherSet(): Int {
    // not warned: parse() of another set
    val fs = newFlagSet("a", ContinueOnError)
    val gs = newFlagSet("b", ContinueOnError)
    val n = fs.int("n", 8, "n")!!
    gs.parse(listOf())
    return n
}

fun parseElsewhere(): Int {
    val n = int("d", 9, "d")!!
    return n
}

fun parseOther() {
    parse()
}

fun main() {
    println(warned())
    println(warnedViaLocal())
    println(warnedSet())
    println(fine())
    println(noParse())
    println(var1())
    println(branches(false))
    println(otherSet())
    println(parseElsewhere())
}
