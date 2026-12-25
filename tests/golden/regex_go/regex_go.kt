// P-515: Go's own `regexp` keeps working beside Kotlin's Regex.
import go.regexp.*

fun main() {
    val own = mustCompile("o+")
    val kotlin = Regex("o+")
    println(own.findString("foo"))
    println(kotlin.find("foo")?.value)
    println(quoteMeta("a.b") == Regex.escape("a.b"))
    println(own.replaceAllString("boo", "0"))
    println("boo".replace(kotlin, "0"))
}
