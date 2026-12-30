// P-833: `x ?: y` in an inlined function whose `x` was given a value that is never null: the value has the type without null, not the pointer of a `String?`
data class User(var name: String?, val tags: List<String>?)

enum class Color { RED, GREEN }

fun maybe(b: Boolean): String? = if (b) "m" else null

inline fun <T> T?.or(other: T): T = this ?: other

inline fun length(s: String?): Int = (s ?: "zz").length

inline fun text(s: String?): String = if (s != null) s else "none"

val top = "t".orEmpty()

fun main() {
    val s: String? = "b"
    println(s.orEmpty().padStart(3, 'x'))
    println("b".orEmpty().drop(5).length)
    val name = "abc"
    println(name.orEmpty().uppercase())
    var changed = "v"
    val before = changed.orEmpty()
    changed += "w"
    println("${before.length} ${changed.orEmpty().length} ${top.length}")
    println("${maybe(true).orEmpty().length} ${maybe(false).orEmpty().length}")
    val user = User("u", listOf("a"))
    println(user.name.orEmpty() + user.tags.orEmpty())
    user.name = null
    println(user.name.orEmpty().length)
    println(5.or(6) + 1)
    println(2.5.or(1.0) * 2)
    println('c'.or('d').code)
    println(Color.RED.or(Color.GREEN).name)
    println("${length("abcd")} ${length(name)} ${length(maybe(false))}")
    println("${text("a").length} ${text(name).length} ${text(maybe(false)).length}")
    println(name.takeIf { it.length > 2 }.orEmpty().length)
    println(run { "k" }.orEmpty().length)
    val any: Any = "b".orEmpty()
    println(any is String)
    val nullable: String? = "b".orEmpty()
    println(nullable)
    println(listOf("a".orEmpty(), name.orEmpty()).map { it.orEmpty().length })
}
