package impl

import api.Renderer

class HtmlRenderer : Renderer {
    override fun render(s: String): String = "<p>$s</p>"
}
