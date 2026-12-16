// P-337: a `mapOf(...)` whose entries make a long Go line, or whose values span lines (func literals), is one entry per line, values in gofmt's column.

enum class Kind { DOCUMENT, HEADING, BLOCKQUOTE, CODE_BLOCK, PARAGRAPH }

fun interface Renderer {
    fun render(depth: Int): String
}

fun renderHeading(depth: Int): String = "h$depth"

fun renderParagraph(depth: Int): String = "p$depth"

fun renderers(): Map<Kind, Renderer> = mapOf(
    Kind.DOCUMENT to Renderer { "doc" },
    Kind.HEADING to Renderer(::renderHeading),
    Kind.PARAGRAPH to Renderer(::renderParagraph),
)

fun names(): Map<String, Int> = mapOf("document" to 1, "heading" to 2, "blockquote" to 3, "code block" to 4, "paragraph" to 5, "thematic break" to 6)

// short: one line
fun short(): Map<String, Int> = mapOf("a" to 1, "b" to 2)

fun main() {
    val r = renderers()
    println(r[Kind.DOCUMENT]!!.render(0))
    println(r[Kind.HEADING]!!.render(2))
    println(r[Kind.PARAGRAPH]!!.render(1))
    println(names()["blockquote"])
    println(short()["b"])
}
