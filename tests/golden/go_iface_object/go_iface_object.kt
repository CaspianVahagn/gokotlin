import go.fmt.fprintf
import go.io.Writer

// P-19 (Q164): an object can implement a Go interface too; Go calls the methods of its one instance
object Counter : Writer {
    var bytes = 0

    override fun write(p: List<Byte>): Int {
        bytes += p.size
        return p.size
    }
}

fun main() {
    fprintf(Counter, "hello %s\n", "world")
    fprintf(Counter, "%d", 12345)
    println(Counter.bytes)
}
