// P-334 (MK-13): function types with named parameters; the names only document, the Go func type has none of them
typealias D = (next: Int) -> Int

fun interface Renderer {
    fun render(n: Int): String
}

typealias Decorator = (next: Renderer) -> Renderer

fun apply(d: D, v: Int) = d(v)

class Config {
    val decorators = HashMap<String, Decorator>()
    var hook: ((name: String, count: Int) -> String)? = null
}

fun twice(f: (value: Int) -> Int): (value: Int) -> Int = { v -> f(f(v)) }

fun main() {
    val d: D = { next -> next + 1 }
    println(apply(d, 2))
    println(apply({ it * 3 }, 2))
    val m = HashMap<String, D>()
    m["inc"] = { next -> next + 10 }
    println(m["inc"]!!(1))
    val c = Config()
    c.decorators["loud"] = { next -> Renderer { n -> next.render(n).uppercase() + "!" } }
    val base = Renderer { n -> "node " + n }
    println(c.decorators["loud"]!!(base).render(7))
    c.hook = { name, count -> name.repeat(count) }
    println(c.hook?.invoke("ab", 3))
    val inferred = twice { value -> value * 2 }
    println(inferred(3))
    val list = listOf<D>({ x -> x - 1 }, d)
    println(list.map { it(5) })
}
