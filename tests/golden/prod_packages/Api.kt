// P-401: `Renderer` has its one implementation in package `impl`, which imports `api`: a call of it from `api` would import `impl` and close
// an import cycle, so it stays an interface call
package api

interface Renderer {
    fun render(s: String): String
}

fun runRenderer(r: Renderer): String = r.render("x")
