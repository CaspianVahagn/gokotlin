// export mode (the .export marker), P-428: a `vararg` that is not the last parameter is the Go slice parameter `tokens []string` of the exported signature, which a Go
// caller passes as `Row([]string{"a"}, nil, f)` (nil reads as an empty array); a last vararg stays the Go variadic `...T`. @GoOverloads adds the variants without the
// trailing defaults, where the vararg is last and so a Go variadic again (`Row1(tokens ...string)` is no variant here: `block` has no default)
import gokotlin.GoOverloads

fun row(vararg tokens: String, onClick: (() -> Unit)? = null, block: () -> Unit) {
    println("row " + tokens.joinToString(",") + (if (onClick == null) "" else " +click"))
    block()
}

fun tail(prefix: String, vararg rest: Int): Int = prefix.length + rest.sum()

@GoOverloads
fun styled(vararg styles: String, width: Int = 10, height: Int = 2): String {
    val a: Array<out String>? = styles
    return a!!.joinToString("+") + "@" + width + "x" + height
}

class Panel(vararg val items: String, val title: String) {
    fun add(vararg more: String, at: Int): Int = items.size + more.size + at
}

fun main() {
    row("a", "b") { println("block") }
    row(onClick = {}) { println("empty") }
    println(tail("ab", 1, 2))
    println(styled("bold", "red"))
    println(styled(height = 5))
    val p = Panel("x", "y", title = "t")
    println(p.add("z", at = 1))
}
