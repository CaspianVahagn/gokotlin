// P-784: an array of `() -> Unit` functions and one of a declaration with `() -> T` are two Go types; the message says which is which.
interface Def<T> { fun all(vararg fs: () -> T); fun arr(fs: Array<() -> T>); fun res(): Array<() -> T> }
fun runAll(vararg fs: () -> Unit) { for (f in fs) f() }
fun runArray(fs: Array<out () -> Unit>) { for (f in fs) f() }
class D : Def<Unit> {
    override fun all(vararg fs: () -> Unit) {
        runAll(*fs)
        runAll({ }, *fs)
        runArray(fs)
        val l = mutableListOf<() -> Unit>()
        l.addAll(fs)
        val k: List<() -> Unit> = fs.toList()
        println(k.size)
        val it = fs.iterator()
        while (it.hasNext()) it.next()()
    }
    override fun arr(fs: Array<() -> Unit>) {}
    override fun res(): Array<() -> Unit> = arrayOf({ println("r") })
}
fun main() {
    val x = arrayOf<() -> Unit>({ println("a") })
    D().all(*x)
    D().arr(x)
    println(D().res().size)
}
