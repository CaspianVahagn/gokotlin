import go.io.Writer

// the member comes from a Kotlin superclass: Go sees no Write on the class, so it has to be declared in the class itself
open class Base {
    open fun write(p: ByteArray): Int = p.size
}

class Sink : Base(), Writer

fun main() {
    println(Sink().write(ByteArray(0)))
}
