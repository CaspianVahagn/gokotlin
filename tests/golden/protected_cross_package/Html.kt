package html

import base.Config

class HtmlConfig : Config() {
    fun setUp(from: Config) {
        name = "html"
        val copy = HtmlConfig()
        copyTo(copy)
        extensions.add("tables")
        println("copy: " + copy.describe())
    }

    override fun label(): String = "html " + super.label()

    override fun kind(): String = "html"
}
