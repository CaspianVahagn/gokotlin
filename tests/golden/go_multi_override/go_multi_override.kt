import go.fmt.*

// P-113: a member that implements a Go method with several results (fmt.State's `Width() (wid int, ok bool)`) is that method
class Spec(var w: Int) : State {
    override fun write(p: List<Byte>): Int = p.size
    override fun width(): Pair<Int, Boolean> = w to (w > 0)
    override fun precision(): Pair<Int, Boolean> {
        if (w > 5) return Pair(w - 5, true)
        return Pair(0, false)
    }
    override fun flag(c: Int): Boolean = c == '+'.code
}

fun describe(s: State): String {
    val (w, wok) = s.width()
    val (p, pok) = s.precision()
    return "$w/$wok $p/$pok"
}

fun main() {
    println(describe(Spec(8)))
    println(describe(Spec(0)))
    // Kotlin gets the Pair back from the member itself
    val spec = Spec(3)
    val (w, ok) = spec.width()
    println("$w $ok")
}
