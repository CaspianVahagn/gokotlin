package app

import api.runRenderer
import impl.HtmlRenderer
import text.Cursor
import text.Navigable
import text.newReader

fun main() {
    val r = newReader()
    r.advance(2)
    r.advance(3)
    println(r.position)
    val n: Navigable = Cursor()
    n.next()
    println(n.next())
    println(runRenderer(HtmlRenderer()))
    // `impl` is neither this package nor the interface's: the rule does not look at the imports this package has, so this stays an interface call
    val h: api.Renderer = HtmlRenderer()
    println(h.render("y"))
}
