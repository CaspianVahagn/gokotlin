// P-784: `Hooks` is used as a type in a file of one selection only; the Go of this file is one for both, so the overrides take `func() struct{}`.
interface Hooks<T> { fun named(fs: Array<() -> T>) }
class Log : Hooks<Unit> { override fun named(fs: Array<() -> Unit>) { for (f in fs) f() } }

fun main() {
    Log().named(arrayOf({ println("class") }))
    more()
}
