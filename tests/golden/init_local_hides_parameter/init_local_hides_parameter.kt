// P-851: a local of an `init` block with the name of a constructor parameter that an object reads later: the parameter keeps its value
interface R { fun read(): Int }
class F(s: Int) {
    val z: R
    init { val s = s + 2; z = object : R { override fun read() = s } }
    val y: R = object : R { override fun read() = s }
}
class F2(s: Int) {
    var n = 0
    init { val s = s + 2; n = s }
    val y: R = object : R { override fun read() = s + n }
}
class F3(s: Int, val g: () -> R = { object : R { override fun read() = s } }) {
    var n = 0
    init { val s = s + 2; n = s }
}
class F4(s: Int) {
    val f: () -> R = { object : R { override fun read() = s } }
    var n = 0
    init { val s = s + 2; n = s }
}
class F5(s: List<Int>) {
    var n = 0
    init { for (s in s) n += s; for (s in 1..s.size) n += s }
    init { val s = s.map { s -> s + 1 }; n += s.size }
    val y: R = object : R { override fun read() = s.size * 10 + n }
}
inline fun each(xs: List<Int>, n: Int, f: (R) -> Unit) { for (x in xs) f(object : R { override fun read() = x + n }) }
fun g(n: Int) { val x = 100; each(listOf(1, 2), x) { val n = it.read() + n; println("g ${object : R { override fun read() = n + x }.read()}") } }
fun main() {
    val f = F(1); println("${f.z.read()} ${f.y.read()}")
    println(F2(1).y.read()); println(F3(1).g().read()); println(F4(1).f().read()); println(F5(listOf(3, 4)).y.read()); g(5)
}
