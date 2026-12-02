import go.io.*
import go.os.*
import go.strings.*

// `use` on Go values that have `Close() error` (Q145): the closed *os.File, an io.ReadCloser, the close failure of a closed file

fun main() {
    val f = createTemp("", "gokt-use")!!
    val name = f.name()
    val n = f.use { out ->
        out.writeString("hello")
    }
    println(n)
    println(readFile(name).size)

    // the file is closed already: the `Close()` error is the exception of `use`
    try {
        f.use { println("body") }
    } catch (e: GoError) {
        println("close failed: " + (e.message != null))
    }

    // the body fails and the close fails too: the body exception goes on, the close failure is suppressed on it
    try {
        f.use { throw IllegalStateException("body") }
    } catch (e: IllegalStateException) {
        println("caught " + e.message + " suppressed " + e.suppressed.size)
    }

    val rc: ReadCloser = nopCloser(newReader("abc"))!!
    val s = rc.use { r -> r.read(mutableListOf<Byte>()) }
    println(s)
    remove(name)
}
