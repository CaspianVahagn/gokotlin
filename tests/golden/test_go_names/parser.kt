// the code under test; its names are not touched (the rule is about test files)
fun testMain(): Int = 1

fun parse(s: String): Int = s.length

fun main() {
    println(parse("abc") + testMain())
}
