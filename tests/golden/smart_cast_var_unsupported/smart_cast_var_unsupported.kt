// P-778: a list of boxes, an Iterable or a sequence of other elements and a function are not read as the narrower value; the way out compiles
interface Shape
class Sq : Shape

fun count(v: List<Int>): Int { var q: Iterable<Int?> = v; q = v; return q.count() }
fun any(v: List<Sq>): Int { var q: Iterable<Shape> = v; q = v; return q.toList().size }
fun boxes(v: List<Int>): Int { var q: List<Int?> = v; q = v; var n = 0; for (x in q) n += x; return n }
fun taken(v: List<Int>): Int { var q: List<Int?> = v; q = v; return sum(q) }
fun sum(xs: List<Int>): Int = xs.sum()
fun sequence(v: Sequence<Sq>): Int { var q: Sequence<Shape> = v; q = v; return q.count() }
fun function(v: () -> Int): Int { var q: () -> Int? = v; q = v; return use(q) }
fun use(f: () -> Int): Int = f()
fun declared(v: List<Int>): Int { var q: Iterable<Int?> = v; q = v; val xs: Iterable<Int?> = q; return xs.count() }

fun main() { println(count(listOf(1))) }
