package app

import base.Config
import base.Plain
import html.HtmlConfig

fun main() {
    val c = HtmlConfig()
    c.register("gfm")
    c.setUp(Config())
    println(c.describe())
    println(Plain().describe())
}
