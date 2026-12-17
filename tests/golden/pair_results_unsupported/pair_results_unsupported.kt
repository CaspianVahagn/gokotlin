// P-349: what a function with Go results for its `Pair` / `Triple` cannot be (yet)

interface Node { fun name(): String }
class Paragraph(val text: String) : Node { override fun name() = text }

interface BlockParser { fun open(line: String): Pair<Node, Int>? }

// a component narrower in Go than the root's: the Go method returns `Node`, a call through the class would need `*Paragraph`
class ParagraphParser : BlockParser {
    override fun open(line: String): Pair<Paragraph, Int> = Paragraph(line) to 0
}

// two roots with different Go results: one Go method cannot have both
interface A { fun get(): Pair<Int, Int> }
interface B<T> { fun get(): T }
class Both : A, B<Pair<Int, Int>> { override fun get(): Pair<Int, Int> = 1 to 2 }

fun main() {
    println(ParagraphParser().open("x"))
    println(Both().get())
}
