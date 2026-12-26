// P-644, P-661: what stays reported about callable references: a comparison with one that is a new Go func value at each use (P-461), a result `Unit` for a `T`.
value class V(val x: Double, val y: Double) {
    fun show(p: String = "<"): String = p + x
    fun <T> tag(t: T): String = "$t"
    companion object { fun of(d: Double) = V(d, d) }
}
fun V.scaled(k: Double) = V(x * k, y * k)
val limit = 3
fun <T> runs(f: () -> T): T = f()
fun main() {
    val v = V(1.0, 2.0)
    println(listOf(v::x).contains(v::x))
    println(listOf(v::scaled).contains(v::scaled))
    println(listOf(::V).indexOf(::V))
    println(listOf(::limit).contains(::limit))
    val tags: List<(Int) -> String> = listOf(v::tag)
    println(tags.contains(v::tag))
    val texts: List<(String) -> String> = listOf(String::uppercase)
    println(texts.contains(String::uppercase))
    println(listOf(V::of).contains(V::of))
    val u: (() -> Unit) -> Unit = ::runs
    u { }
}
