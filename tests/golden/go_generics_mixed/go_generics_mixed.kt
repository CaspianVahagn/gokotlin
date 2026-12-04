import go.io.Reader
import go.sync.atomic.Pointer as AtomicPointer
import go.weak.make

class Config(val name: String)

fun main() {
    // P-26 (Q159): `weak.Make[T any](ptr *T) Pointer[T]` uses `T` as `*T` and as the argument of a generic type. A class (a pointer in Kotlin, a struct by value in Go) cannot serve both
    // without a conversion, so it is reported at the call, with the position (a type that is not a struct would do)
    val p = make(Config("a"))
    println(p)

    // Q403: `atomic.Pointer[T]` uses `T` as `*T`; for an interface that is a pointer to an interface value in Go, but Kotlin's `Reader?` is the interface value itself
    println(AtomicPointer<Reader>().load())
}
