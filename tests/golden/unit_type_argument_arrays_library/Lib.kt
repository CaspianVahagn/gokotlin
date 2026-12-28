package lib

// P-784: arrays of functions of a library class that fills in `Unit` for a type parameter
interface Def<T> { fun all(vararg fs: () -> T); fun res(): Array<() -> T> }
fun <T> functions(f: () -> T): Array<() -> T> = arrayOf(f)
open class Impl : Def<Unit> {
    override fun all(vararg fs: () -> Unit) { for (f in fs) f() }
    override fun res(): Array<() -> Unit> = functions { println("r") }
}
class Box<T>(val fs: Array<() -> T>)
