// NG-004 (P-446, P-544): the usual builder DSL compiles without a warning: a builder is `BuildX` beside a class, `WithX` beside a property (ADR-0065)
class Options(val port: Int, val maxPayload: Int)

class LimitsBuilder {
    var maxPayload = 1024
}

class OptionsBuilder {
    var port = 4222
    val limits = LimitsBuilder()
    inline fun limits(block: LimitsBuilder.() -> Unit) = limits.block()
    fun build(): Options = Options(port, limits.maxPayload)
}

inline fun options(block: OptionsBuilder.() -> Unit): Options {
    val b = OptionsBuilder()
    b.block()
    return b.build()
}

fun main() {
    val o = options {
        port = 1
        limits { maxPayload = 2 }
    }
    println(o.port)
    println(o.maxPayload)
    println(options { }.maxPayload)
}
