interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }

// a list inside a function type of another Go type is converted in the adapter closure: copied into the wider element type (`rt.WidenList`), or a list of
// values into a list of their boxes (`rt.PtrList`); a parameter the other way round (P-194: what `rt.WidenList` cannot convert is a diagnostic,
// golden list_function_box_widen_unsupported)
fun shapes(f: () -> List<Sq>): () -> List<Shape> = f
fun boxes(f: () -> List<Double>): () -> List<Double?> = f
fun anyOf(f: () -> List<Int>): () -> List<Any> = f
fun consumer(f: (List<Shape>) -> Int): (List<Sq>) -> Int = f

fun main() {
    println(shapes { listOf(Sq(2), Sq(3)) }().sumOf { it.area() })
    val b = boxes { listOf(1.5) }()
    println("${b[0]} ${b.size}")
    println(anyOf { listOf(1, 2) }()[0] is Int)
    println(consumer { xs -> xs.size }(listOf(Sq(1))))
}
