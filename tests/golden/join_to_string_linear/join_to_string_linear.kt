// P-469: joinToString is linear: strings.Join for a List<String> without a transform, else a strings.Builder.
value class Id(val raw: String)

class Item(val name: String, val size: Int) {
    override fun toString() = "<$name>"
}

var calls = 0

fun next(label: String, value: String): String {
    calls++
    println("$calls $label")
    return value
}

fun <T> generic(xs: List<T>): String = xs.joinToString("/")

fun main() {
    val xs = listOf("a", "b", "c")
    println(xs.joinToString())
    println(xs.joinToString("+", "[", "]"))
    println(xs.joinToString(prefix = "> "))
    println(xs.joinToString(postfix = "."))
    println(listOf<String>().joinToString(prefix = "(", postfix = ")"))
    println(listOf<Int>().joinToString())
    println(listOf(1, 2, 3).joinToString())
    println(listOf<String?>("a", null).joinToString())
    println(listOf(Id("q"), Id("r")).joinToString())
    println(listOf(1.0, 2.5).joinToString("; ", "{", "}"))
    println(listOf('a', 'b').joinToString(""))
    println(listOf(Item("x", 1)).joinToString())
    println(listOf(listOf(1), listOf(2, 3)).joinToString())
    println(generic(xs))
    val ms = mutableListOf("m", "n")
    println(ms.joinToString("-"))

    println(xs.joinToString(next("separator", ","), next("prefix", "<"), next("postfix", ">")))
    println(listOf(1, 2).joinToString(next("separator", ","), next("prefix", "<"), next("postfix", ">")))

    println(xs.joinToString { it.uppercase() })
    println(listOf(1, 2).joinToString("|", "<") { "n$it" })
    println(listOf(listOf("a", "b"), listOf("c")).joinToString(";") { joined -> joined.joinToString(",") { it + it } })
    println(first(listOf(1, 2, 3)))

    println(sequenceOf("u", "v").joinToString())
    println(sequenceOf(1.5, 2.0).map { it * 2 }.joinToString(prefix = "~") { "$it" })
    println(arrayOf("a", "b").joinToString())
    println(intArrayOf(4, 5).joinToString("", "#"))

    val items = listOf(Item("i", 1), Item("j", 2))
    println(items.map { it.name }.joinToString())
    println(items.map { it.size }.joinToString("; ", "(", ")"))
    println(items.filter { it.size > 1 }.joinToString())
    println(items.filter { it.size > 1 }.joinToString(prefix = "!") { it.name })
    println(items.map { it.name }.joinToString(""))
}

fun first(xs: List<Int>): String {
    val text = xs.joinToString {
        if (it == 2) return "early $it"
        "$it"
    }
    return text
}
