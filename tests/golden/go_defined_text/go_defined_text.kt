import go.encoding.json.Number
import go.html.template.CSS
import go.html.template.HTML
import go.net.http.SameSite
import go.net.http.SameSiteLaxMode

// P-571: a defined Go string is made from a Kotlin String and read back; a template prints a Go value as println does
class Page(var title: HTML, val site: SameSite) {
    fun describe() = "page $title ($site)"
}

fun bold(s: String): HTML = HTML("<b>$s</b>")

fun main() {
    val page = Page(HTML("<i>a</i>"), SameSiteLaxMode)
    println(page.title)
    println(page.describe())
    page.title = bold("x")
    println("title: ${page.title} ${page.title.toPlainString().length}")
    println(page.title.toString() + page.site)
    println(bold("x") == HTML("<b>x</b>"))
    val n = Number("12")
    println("$n ${n.toPlainString()} ${n.int64() + 1}")
    val sizes = mapOf(CSS("a") to 1, CSS("b") to 2, CSS("a") to 3)
    println(sizes.size)
    println(sizes[CSS("a")])
    val sb = StringBuilder()
    sb.append(page.title).append(page.site).appendLine(n)
    print(sb)
}
