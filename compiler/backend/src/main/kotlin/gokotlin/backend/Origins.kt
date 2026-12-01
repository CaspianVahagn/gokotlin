package gokotlin.backend

import org.jetbrains.kotlin.ir.expressions.IrStatementOriginImpl

/**
 * gokotlin-specific IR origins: markers that lowerings leave for [IrToGo] where the IR has no node of its own.
 * They never leak outside the backend, nothing interprets them as Kotlin semantics.
 */
object GoktOrigins {
    /** `IrWhen` whose branch conditions are all `subject == constant` (S1-03): printed as a Go `switch subject { case ...: }`. */
    val SWITCH = IrStatementOriginImpl("GOKT_SWITCH")

    /** `IrWhen` whose branch conditions are all `subject is T` (S1-03 skeleton): printed as a Go type switch. */
    val TYPE_SWITCH = IrStatementOriginImpl("GOKT_TYPE_SWITCH")

    /**
     * `IrWhileLoop` that is a counting loop (S1-04). Shape, produced by `ForLoopsLowering`:
     * the induction variable `VAR i = first` directly before the loop, `condition` = `i <cmp> bound`, and the last statement of
     * the body is `i = <step constant>` with origin [RANGE_STEP] (positive: `i += s`, negative: `i -= s`). In Go it is
     * `for i := first; i <cmp> bound; i++ { body }`; the step statement is the loop's post statement, so `continue` still steps.
     */
    val RANGE_FOR = IrStatementOriginImpl("GOKT_RANGE_FOR")
    val RANGE_STEP = IrStatementOriginImpl("GOKT_RANGE_STEP")

    /** `IrDoWhileLoop` whose test was moved into the body as `if (!cond) break` (a `continue` in it would skip that test). */
    val DO_WHILE = IrStatementOriginImpl("GOKT_DO_WHILE")

    /**
     * Initializer of a top-level property that needs statements (S1-09): `IrBlock` whose only statement is a local-function-shaped
     * `IrSimpleFunction` (no parameters, returns the property type). Printed as `func() T { ... }()`.
     */
    val INIT_FUNC = IrStatementOriginImpl("GOKT_INIT_FUNC")
}
