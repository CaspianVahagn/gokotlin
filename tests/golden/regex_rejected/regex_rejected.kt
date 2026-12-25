// P-515 (ADR-0062): a constant pattern that RE2 lacks or reads differently, and the functions that start at an index.
const val AHEAD = "a(?=b)"

fun main() {
    println(Regex(AHEAD))
    println(Regex("(?<!a)b"))
    println(Regex("(a)\\1"))
    println("a++".toRegex())
    println(Regex("(?>a)", RegexOption.IGNORE_CASE))
    println("[a-z&&[^b]]".toRegex(setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)))
    println(Regex("[a[bc]]"))
    println(Regex("a\\v"))
    println(Regex("(?U)a+"))
    val re = Regex("a")
    println(re.find("aaa", 1))
    println(re.findAll("aaa", 1).count())
    println(re.matchAt("aaa", 1))
    println(re.matchesAt("aaa", 1))
    val groups = re.find("a")!!.groups
    println(groups[0] == groups[0])
}
