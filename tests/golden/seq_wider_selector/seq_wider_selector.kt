// P-870: a function of a wider parameter, `(Any?) -> String` for the elements `Int`, in the functions of a sequence and of a list.
fun main() {
    val f: (Any?) -> String = { "v$it" }
    val t: (Any?) -> Boolean = { it != 1 }
    val d: (Any?) -> Double = { it.toString().toDouble() }
    val u: (Any?) -> Unit = { print("<$it>") }
    val g: (Int, Any?) -> String = { i, x -> "$i$x" }
    val s = sequenceOf(3, 1)
    println(s.sortedBy(f).toList())
    println(s.sortedBy(d).toList())
    println(s.sortedByDescending(f).toList())
    println(s.sortedByDescending(d).toList())
    println(s.map(f).toList())
    println(s.mapIndexed(g).toList())
    println(s.filter(t).toList())
    println(s.filterNot(t).toList())
    println(s.onEach(u).toList())
    println(s.takeWhile(t).toList())
    println(s.dropWhile(t).toList())
    println(s.distinctBy(f).toList())
    println(s.flatMap(fun(x: Any?) = listOf(x, x)).toList())
    println(s.flatMap(fun(x: Any?) = sequenceOf(x, x)).toList())
    println(s.zip(s, fun(x: Any?, y: Any?) = "$x$y").toList())
    println(s.zipWithNext(fun(x: Any?, y: Any?) = "$x$y").toList())
    println(s.runningFold("a", fun(x: Any?, y: Any?) = "$x$y").toList())
    println(s.runningReduce(fun(x: Any?, y: Any?) = 1).toList())
    println(s.scan("a", fun(x: Any?, y: Any?) = "$x$y").toList())
    println(s.mapNotNull(f).toList())
    println(s.maxByOrNull(f))
    println(s.joinToString(transform = f))
    println(s.sumOf(d))
    println(s.any(t))
    println(s.partition(t))
    println(s.indexOfFirst(t))
    println(generateSequence(1, fun(x: Any?): Int? = if (x == 1) 2 else null).toList())
    val l = listOf(3, 1)
    println(l.sortedBy(f)); println(l.sortedByDescending(d)); println(l.map(f)); println(l.filter(t)); println(l.sortedWith(compareBy(f)))
    val ml = mutableListOf(3, 1); ml.sortBy(f); println(ml); ml.sortByDescending(d); println(ml); ml.removeAll(t); println(ml)
    println(arrayOf(3, 1).sortedBy(f)); println(intArrayOf(3, 1).sortedBy(f)); println(setOf(3, 1).sortedBy(f)); println(l.binarySearchBy("v1", selector = f))
}
