import go.fmt.Stringer
import go.hash.Hash
import go.io.Writer
import go.io.fs.FileInfo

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

// two Go interfaces whose methods of one name have different signatures cannot both be satisfied
abstract class Both : Hash, FileInfo

fun main() {
    println(Label().string())
}
