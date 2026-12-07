import go.fmt.*

class Spec(var w: Int) : State {
    override fun write(p: List<Byte>): Int = p.size
    override fun width(): Pair<Int, Boolean> = w to (w > 0)
    override fun precision(): Pair<Int, Boolean> = Pair(0, false)
    override fun flag(c: Int): Boolean = false
}

fun main() {
    val s = Spec(1)
    val f = s::width
    println(f())
}
