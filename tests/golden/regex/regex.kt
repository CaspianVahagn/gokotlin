// P-515 (ADR-0062): Regex is Go's regexp. Expected output from JVM Kotlin 2.4.21, except where the ADR names a difference: ranges count
// bytes, `.` stops only at `\n`, an empty match directly after a match is skipped, and `options` / `escape` print as Go has them.
val DATE = Regex("(?<year>\\d{4})-(\\d\\d)")
const val DIGITS = "[0-9]+"

fun tell(name: String, s: String): String {
    println("eval $name")
    return s
}

fun probes() {
    println("a1b2".split(Regex("[0-9]")))
    println("abc".contains(Regex("b.")))
    println("a1b22".replace(Regex(DIGITS), "#"))
    println("abc".toRegex().matches("abc"))
    println(Regex("a(b)c").find("xabcx")?.value)
    println(Regex("a(b)c").find("xabcx")?.groupValues)
    println(Regex("[0-9]+").findAll("a1b22").map { it.value }.toList())
    println("abc".matches(Regex("a.c")))
}

fun matching(re: Regex, s: String) {
    println("$re ${re.pattern} [$s] ${re.matches(s)} ${s matches re} ${re.containsMatchIn(s)} ${re in listOf(re)} ${re in s}")
    println(re.matchEntire(s)?.value)
    val m = re.find(s)
    if (m == null) {
        println("no match")
        return
    }
    println("${m.value} ${m.groupValues} ${m.groups.size} ${m.next()?.value} ${m.next()?.next()?.value}")
}

fun dates(s: String) {
    for (m in DATE.findAll(s)) {
        val (year, month) = m.destructured
        println("$year/$month ${m.groups["year"]?.value} ${m.groups[2]?.value} ${m.destructured.toList()}")
        println("${s.substring(m.range)} ${m.range.first} ${m.range.last}")
    }
}

fun ranges(s: String) {
    val m = Regex("b+").find(s)!!
    println(s.substring(m.range))
    for (i in m.range) print("$i ")
    println()
    println(3 in m.range)
    println("${Regex("c").find(s)!!.range.first} ${Regex("c").find(s)!!.range.last}")
    val r = m.range
    println("${r.first}..${r.last}")
    val g = Regex("(a)(x)?").find(s)!!
    println("${g.groups[1]} ${g.groups[2]} ${g.groupValues} ${g.groups[1]?.let { it.range.first }}")
    val group = g.groups[1]!!
    println(s.substring(group.range))
}

fun replacing(s: String) {
    val re = Regex("(?<k>[a-z]+)=([0-9]+)")
    println(re.replace(s, "$2 is \${k} \\$"))
    println(s.replace(re, "$0$0"))
    println(re.replace(s) { "<${it.groupValues[2]}$1>" })
    println(s.replace(re) { it.value.uppercase() })
    println(re.replaceFirst(s, "first"))
    println(s.replaceFirst(re, "$1"))
    println(s.replace(re, Regex.escapeReplacement("\$1\\")))
}

fun splitting(s: String) {
    println(s.split(Regex("\\s*,\\s*")))
    println(Regex("\\s*,\\s*").split(s, 2))
    println(s.split(Regex(",")).size)
    println("abc".split(Regex("")))
    println("".split(Regex(",")))
}

fun options() {
    println(Regex("AbC", RegexOption.IGNORE_CASE).matches("abc"))
    println("aBc".toRegex(RegexOption.IGNORE_CASE).find("xxABCxx")?.value)
    println(Regex("^b$", RegexOption.MULTILINE).containsMatchIn("a\nb\nc"))
    println(Regex("a.b", RegexOption.DOT_MATCHES_ALL).matches("a\nb"))
    println(Regex("a.b").matches("a\nb"))
    println(Regex("a.b", RegexOption.LITERAL).find("aXb a.b")?.value)
    println(Regex.fromLiteral("(?=)").containsMatchIn("x(?=)x"))
    println("x(?=)".replace("(?=)".toRegex(setOf(RegexOption.LITERAL, RegexOption.IGNORE_CASE)), "!"))
    println(Regex(Regex.escape("1+1=2?")).matches("1+1=2?"))
    val both = Regex("É.", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    println(both.options.size)
    println(both.matches("é\n"))
}

// text that is not ASCII: a dot is a code point, a range counts bytes
fun unicode(s: String) {
    println(Regex(".").findAll(s).count())
    println(Regex(".").replace(s, "-"))
    println(Regex("e").findAll(s).map { "${it.range.first}" }.toList())
    for (m in Regex("[^ ]+").findAll(s)) println("${m.value} ${s.substring(m.range) == m.value}")
}

// gokotlin only: `substring` counts bytes, so "xé".substring(0, 2) is broken UTF-8 (the JVM has no such text). A broken byte is one character
// for `.`, and it stays as it is in what a match and a replacement cut out.
fun broken(s: String) {
    println("${s.length} ${Regex(".").findAll(s).count()} ${Regex("x").containsMatchIn(s)}")
    println("${Regex("x").replace(s, "").length} ${Regex("x").split(s).map { it.length }}")
    println("${Regex("x.").find(s)!!.value == s} ${Regex("x(.)").find(s)!!.range.last}")
}

fun runtime(pattern: String) {
    try {
        println(Regex(pattern).find("aaa")?.value)
    } catch (e: IllegalArgumentException) {
        println("bad pattern")
    }
}

fun failures() {
    val m = Regex("(a)").find("a")!!
    try {
        println(m.groupValues[2])
    } catch (e: IndexOutOfBoundsException) {
        println("index")
    }
    try {
        println(m.groups[5])
    } catch (e: IndexOutOfBoundsException) {
        println("group")
    }
    try {
        println(m.groups["x"])
    } catch (e: IllegalArgumentException) {
        println("name")
    }
    try {
        println("a".replace(Regex("a"), "$3"))
    } catch (e: IndexOutOfBoundsException) {
        println("replacement group")
    }
    try {
        println("a".replace(Regex("a"), "$"))
    } catch (e: IllegalArgumentException) {
        println("replacement")
    }
    try {
        println("a,b".split(Regex(","), -1))
    } catch (e: IllegalArgumentException) {
        println("limit")
    }
    println("b".replace(Regex("a"), "$"))
}

// the types in the program's own declarations; a Regex is equal only to itself, also one of the same constant pattern
data class Rule(val name: String, val pattern: Regex)

class Lexer {
    private val word = Regex("[a-z]+")
    val space: Regex by lazy { Regex("\\s+") }
    var last: MatchResult? = null
    fun run(s: String): List<MatchResult> {
        last = word.find(s)
        return word.findAll(s).toList()
    }
}

fun types(option: RegexOption) {
    println(Regex("a") == Regex("a"))
    val rule = Rule("a", Regex("a"))
    println(rule == rule.copy())
    println(rule == Rule("a", Regex("a")))
    println(rule)
    val lexer = Lexer()
    println(lexer.run("ab cd").map { it.value })
    println("${lexer.last?.value} ${lexer.space.split("a  b")}")
    val byName = mutableMapOf<String, Regex>()
    byName["k"] = "k+".toRegex()
    println(byName["k"]!!.matches("kkk"))
    var none: MatchResult? = null
    println("${none?.value} $none")
    println(when (option) { RegexOption.MULTILINE -> "multiline"; else -> "other" })
    println("$option ${option == RegexOption.MULTILINE} ${setOf(RegexOption.MULTILINE).contains(option)}")
    println(option)
}

fun main() {
    types(RegexOption.MULTILINE)
    probes()
    matching(Regex("[0-9]+"), "a1b22c333")
    matching(Regex("[0-9]+"), "123")
    matching(Regex("x"), "")
    matching(Regex("a|ab"), "ab")
    dates("on 2024-03 and 2025-11.")
    ranges("abbbc")
    replacing("width=10, height=20, x")
    splitting("a , b,c,")
    options()
    unicode("héllo é e\u0301 \uD83C\uDDE9\uD83C\uDDEA \uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66 e")
    broken("x\u00e9".substring(0, 2))
    runtime("a+")
    runtime("a(?=b)")
    runtime("a(")
    runtime(listOf("a", "++").joinToString(""))
    failures()
    // evaluated once, in order
    println(tell("input", "aXa").replace(Regex(tell("pattern", "X")), tell("replacement", "-")))
    println(tell("input", "abc").matches(tell("pattern", "a.c").toRegex()))
    println(Regex(tell("pattern", "b")).find(tell("input", "abc"))?.value)
    println(tell("receiver", "a.c").toRegex().containsMatchIn(tell("input", "abc")))
    println(tell("receiver", "b").toRegex().replace(tell("input", "abc"), tell("replacement", "-")))
    println(tell("receiver", "b").toRegex().replaceFirst(tell("input", "abc"), tell("replacement", "+")))
    println(tell("receiver", "b").toRegex().split(tell("input", "abc")))
    println(tell("receiver", "b").toRegex().replace(tell("input", "abc")) { "=" })
    println(tell("receiver", "b").toRegex() matches tell("input", "abc"))
    var last: MatchResult? = Regex("o").find("foo")
    while (last != null) {
        println(last.range.first)
        last = last.next()
    }
    println(Regex("o").findAll("foo").first().value)
}
