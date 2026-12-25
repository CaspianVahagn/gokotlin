// P-491: a function value with a wider parameter as a `fun interface` without a `T?`.
fun interface Fmt<T> { fun fmt(x: T): String }
fun main() { val v = Fmt<String>(fun(x: Any?): String = "$x"); println(v.fmt("a")); val g: (Any) -> String = { "g$it" }; println(Fmt<String>(g).fmt("k")); var h: (Any) -> String = { "h$it" }; val w = Fmt<String>(h); h = { "other" }; println(w.fmt("x")); println(h(1)) }
