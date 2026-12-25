// P-487: `run { null }` and `xs.getOrNull(1)` as the `T?` of a generic function or class (no override).
fun <T> show(x: T?): String = if (x == null) "null!" else "v$x"
class Dog(val n: String)
class Box<T>(var v: T?) { fun set(x: T?) { v = x }; fun or(x: T?): T? = v ?: x }
fun main() {
    val e = emptyList<Int>()
    println(show<Int>(listOf(5).getOrNull(1))); println(show<Int>(run { null })); println(show<Dog>(run { null })); println(show<Any>(run { null })); println(show<List<Int>>(run { null }))
    val b = Box<Int>(run { null }); b.v = run { null }; b.set(run { null }); println(b.or(run { null })); println(b.v); println(b.or(e.firstOrNull()))
    val c = Box<Dog>(run { null }); c.v = run { null }; c.set(run { null }); println(c.or(run { null })); println(c.v)
}
