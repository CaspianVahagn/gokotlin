// P-784: the same with an array that exists: the message names the use of `Hooks` in Use.kt.
interface Hooks<T> { fun named(fs: Array<() -> T>) }
class Log : Hooks<Unit> {
    override fun named(fs: Array<() -> Unit>) { for (f in fs) f() }
}
