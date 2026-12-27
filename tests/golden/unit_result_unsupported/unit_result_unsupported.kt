// P-662: where a function value without a result stays a diagnostic: inside a list or a map (the Go element types differ), and a `T?` of `Unit`.
fun <T> all(fs: List<() -> T>): Int { for (f in fs) f(); return fs.size }
fun <T> opt(f: () -> T?): Int { f(); return 1 }
fun <T> values(fs: Map<String, () -> T>): Int { for (f in fs.values) f(); return fs.size }
class Box<T>(val fs: MutableList<() -> T>) { fun go(): Int { for (f in fs) f(); return fs.size } }
fun main() {
    val fs: List<() -> Unit> = listOf({ println("a") }, { println("b") })
    println(all(fs))
    println(opt { println("a") })
    val m = mapOf<String, () -> Unit>("a" to { println("a") })
    println(values(m))
    val l = mutableListOf<() -> Unit>()
    println(Box(l).go())
}
