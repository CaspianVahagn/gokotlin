import go.context.background
import go.context.withCancel
import go.io.Writer

// P-131 (Q440): `Err()` is a value since P-131; as a statement its result is dropped, which the compiler warns about (line 16).
// The golden runner compares diagnostics only for a case that fails, so the case also holds the error of go_iface_inherited.
open class Base {
    open fun write(p: List<Byte>): Int = p.size
}

class Sink : Base(), Writer

fun main() {
    val (ctx, cancel) = withCancel(background())
    cancel!!()
    ctx!!.err()
    println(ctx.err() != null)
}
