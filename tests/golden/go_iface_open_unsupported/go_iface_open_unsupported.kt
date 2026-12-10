import go.fmt.Stringer
import go.io.Writer

// P-46: a Go method that needs no wrapper is the member itself, so it cannot come from a superclass
open class Named {
    open fun string(): String = "named"
}

class Label : Named(), Stringer

// a member that overrides a Kotlin member and a Go method that needs a wrapper: the Go name `Write` would have two signatures
open class Base {
    open fun write(p: List<Byte>): Int = p.size
}

class Sink : Base(), Writer {
    override fun write(p: List<Byte>): Int = p.size + 1
}

fun main() {
    println(Label().string())
}
