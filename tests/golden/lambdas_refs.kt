fun ret(x: Int): Int = x
fun run0(f: (Int) -> Unit) { f(1) }
fun main() {
    run0(::ret)
    fun loc(x: Int) = x + 1
    val r = ::loc
    println(r(1))
}
