interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }

// a list is widened by a copy that type-asserts each element: a function of another Go type does not pass it, so this is a diagnostic, not a
// panic at run time (P-192); `fs.map { f -> fun(): Shape = f() }` builds the list of the target type
fun widen(fs: List<() -> Sq>): List<() -> Shape> = fs

fun main() {
    println(widen(listOf({ Sq(2) }))[0]().area())
}
