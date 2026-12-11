import go.context.background

// P-193: the follow-up errors of a destructuring of an unresolved call are found on the tree, not in the text. Between the declaration and the
// uses: a '{' char literal and a string with an unbalanced brace. A nested block declares its own `cancel` (not an error source), a lambda calls
// the variable. Reported: the unresolved `withCancel` with its import, and the real unresolved `cancel` and `ctx` outside the declaration's scope.
fun scoped(ok: Boolean) {
    if (ok) {
        val (ctx, cancel) = background().withCancel()
        val brace = '{'
        println("{ $brace")
        val later = { cancel() }
        run {
            val cancel = { println("inner") }
            cancel()
        }
        defer { cancel() }
        later()
        println(ctx.err() == null)
    }
    cancel()
}

fun other() {
    println(ctx)
}

fun main() {
    scoped(true)
    other()
}
