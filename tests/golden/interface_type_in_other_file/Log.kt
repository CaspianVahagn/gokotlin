// P-784: one use of `Hooks` as a type, in Use.kt, and the overrides of Log.kt take `func() struct{}`.
interface Hooks<T> { fun named(fs: Array<() -> T>) }
class Log : Hooks<Unit> {
    override fun named(fs: Array<() -> Unit>) { for (f in fs) f() }
}
