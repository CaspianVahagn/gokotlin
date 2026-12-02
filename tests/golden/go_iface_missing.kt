import go.io.Writer

// A class that names a Go interface has to implement every method of it
class Half : Writer {
    fun other() = 1
}

fun main() {
    println(Half().other())
}
