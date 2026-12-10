import go.io.*

// P-164 (GK-026): a Go variadic of an interface element takes nil (io.MultiWriter(writers ...Writer)); the Kotlin element is nullable.
fun writers(vararg ws: Writer?): Writer? = multiWriter(*ws)

fun main() {
    val w = writers(null, null)
    println(w != null)
    val none = writers()
    println(none != null)
}
