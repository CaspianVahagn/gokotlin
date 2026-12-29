// P-819: Kotlin 2.5 refuses an `internal inline` function that uses a private type of the file or the class: its body is copied to places that do not see the type
class Box<T>(val value: T)

private class Hidden

private fun make(): Box<Hidden>? = null

internal inline fun signature(f: () -> Unit) {
    println(make())
    f()
}

internal inline fun type(f: () -> Any) {
    println(f() is Hidden)
}

class Outer {
    private class Inner

    private fun inner(): Inner? = null

    internal inline fun member(f: () -> Unit) {
        println(inner())
        f()
    }
}

// a type that the body declares itself is fine
internal inline fun own(f: () -> Unit) {
    val o = object { val i = 1 }
    println(o.i)
    f()
}

fun main() {
    signature { }
    type { 1 }
    Outer().member { }
    own { }
}
