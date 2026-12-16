import go.io.fs.PathError
import go.io.fs.ReadFileFS
import go.os.open
import go.sync.atomic.Pointer
import go.testing.fstest.MapFS

// P-322: a GoError is the Kotlin exception around a Go error, never a Go type (its `err` is the Go value); no Kotlin exception is a Go struct or named type;
// a generic Go type has no instantiation that Kotlin can test for
fun main() {
    try {
        open("/nonexistent/x.txt")
    } catch (e: GoError) {
        println((e as PathError).op)
        println(e is ReadFileFS)
        when (e) {
            is ReadFileFS -> println("fs")
            else -> println("other")
        }
    } catch (e: Exception) {
        println(e as? MapFS)
    }
    val x: Any = "x"
    println(x is Pointer<*>)
}
