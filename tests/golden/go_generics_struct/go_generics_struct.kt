import go.sync.atomic.*

class Config(val name: String, val retries: Int)

fun main() {
    // P-26 (Q159): a class as the type argument of `atomic.Pointer[T]`. The Go methods use `T` only as `*T`, and Kotlin's `Config?` is the Go `*Config`, so the instantiation is the struct and
    // no conversion is written
    val current = Pointer<Config>()
    println(current.load() == null)

    val first = Config("first", 1)
    current.store(first)
    println(current.load()!!.name)

    val second = Config("second", 2)
    println(current.compareAndSwap(second, first))
    println(current.compareAndSwap(first, second))
    println(current.load()!!.retries)

    val old = current.swap(Config("third", 3))
    println(old!!.name)
    println(current.load()!!.name)
}
