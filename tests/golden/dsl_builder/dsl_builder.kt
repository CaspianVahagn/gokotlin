@DslMarker
annotation class HtmlDsl

@HtmlDsl
class Tag(val name: String) {
    var attrs = ""
    var children = ""
    fun attr(key: String, value: String) {
        attrs = attrs + " " + key + "=\"" + value + "\""
    }
    fun text(s: String) {
        children = children + s
    }
    fun tag(name: String, init: Tag.() -> Unit) {
        val t = Tag(name)
        t.init()
        children = children + t.render()
    }
    fun render(): String = "<" + name + attrs + ">" + children + "</" + name + ">"
}

@HtmlDsl
class Html {
    var children = ""
    fun head(init: Tag.() -> Unit) {
        children = children + build("head", init)
    }
    fun body(init: Tag.() -> Unit) {
        children = children + build("body", init)
    }
    fun render(): String = "<html>" + children + "</html>"
}

fun build(name: String, init: Tag.() -> Unit): String {
    val t = Tag(name)
    t.init()
    return t.render()
}

fun html(init: Html.() -> Unit): Html {
    val h = Html()
    h.init()
    return h
}

fun main() {
    var clicks = 0
    val page = html {
        head { tag("title") { text("Hi") } }
        body {
            attr("class", "main")
            text("hello")
            tag("p") {
                attr("id", "x")
                text("para")
                clicks++
                tag("b") { attr("outer", this@body.attrs) }
            }
        }
    }
    println(page.render())
    println(clicks)
    println(Tag("div").apply { text("inline") }.render())
    // a receiver lambda stored in a value, called with the receiver as `t.f()` and as `f(t)`
    val stamp: Tag.() -> Unit = { attr("stamp", "1") }
    val tagged = Tag("i")
    tagged.stamp()
    stamp(tagged)
    println(tagged.render())
    println(Tag("b").run { text("w"); render() })
    // a local extension function: its receiver is the first parameter
    fun Tag.shout(s: String) {
        text(s + "!")
    }
    val loud = Tag("u")
    loud.shout("yo")
    println(loud.render())
}
