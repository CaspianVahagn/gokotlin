package app

import lib.*

fun runIt(f: () -> Unit) = f()

class Own : Impl() {
    override fun all(vararg fs: () -> Unit) { super.all(*fs); fs.forEach { runIt(it) } }
}

fun main() {
    val d: Def<Unit> = Own()
    d.all({ println("a") }, { println("b") })
    for (f in d.res()) f()
    for (f in Impl().res()) runIt(f)
    val b = Box(functions { println("c") })
    b.fs.forEach { it() }
    val f = b.fs[0]
    f()
    println(b.fs.size)
}
