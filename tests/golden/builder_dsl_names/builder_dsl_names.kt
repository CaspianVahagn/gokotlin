// NG-004 (P-446): the usual builder DSL compiles without a warning: the inline builders yield the name (ADR-0047), no Go code calls them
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
