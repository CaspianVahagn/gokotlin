fun main() {
    val x: Any = listOf(1, 2)
    println(x is List<*>)
}

// P-743: one of each kind of target, with the message's reason and way out
enum class Color { RED, GREEN }
interface Shape
fun array(x: Any) = x !is IntArray
fun map(x: Any) = x is Map<*, *>
fun enumTest(x: Any) = x is Color
fun enumCast(x: Any) = x as? Color
fun function(x: Any) = x is Function0<*>
fun charSequence(x: Any) = x is CharSequence
fun comparable(x: Any) = x is Comparable<*>
fun lazyValue(x: Any) = x is Lazy<*>
fun iterable(x: Any) = x as Iterable<Int>
fun projected(x: Any) = x as List<out Shape>
fun fixed(x: Collection<Int>) = x is List<*>
fun branch(x: Any) = when (x) {
    is Set<*> -> 1
    else -> 2
}
fun smart(x: Any) {
    if (x is List<*>) println(x.size)
}
fun pair(x: Any) = when (x) {
    is Pair<*, *> -> 1
    else -> 2
}
fun pairCast(x: Any) {
    println(x as Pair<*, *>)
}
fun triple(x: Any) = when (x) {
    is Triple<*, *, *> -> 1
    else -> 2
}
