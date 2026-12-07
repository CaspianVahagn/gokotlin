package sinks

import go.io.Writer
import go.strings.Builder

// P-120 (Q474, Q476): an open class implements the Go interface io.Writer (its `write` has a wrapper, `Write`); a generic class extends it, and another Kotlin package calls `write`
open class Sink(protected val out: Builder) : Writer {
    var calls = 0

    override fun write(p: List<Byte>): Int {
        calls++
        out.writeString(p.toByteArray().decodeToString())
        return p.size
    }
}

// the Go method set does not depend on T: the wrapper of the base struct is the one that Go calls
class Tagged<T>(out: Builder, val tag: T) : Sink(out) {
    fun describe(): String = "tag " + tag + ", " + calls + " writes"
}
