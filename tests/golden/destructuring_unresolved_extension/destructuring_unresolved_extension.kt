import go.context.background

// P-187 (GK-030): an extension of gokotlin.concurrent without its import, in a destructuring declaration. One error, naming the import; the
// `component1()` / `component2()` errors of the unresolved call's error type and the calls `cancel()` of a variable of that type are its
// consequences and are not reported.
fun main() {
    val (ctx, cancel) = background().withCancel()
    defer { cancel() }
    println(ctx.err() == null)
    cancel()
}
