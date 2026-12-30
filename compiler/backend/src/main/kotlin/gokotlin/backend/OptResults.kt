package gokotlin.backend

import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.types.classFqName

/**
 * P-374 (ADR-0055 phase 2 follow-up): a function, member or interface method whose result is `X?` of a value class with several properties and whose Go
 * result P-348 made `rt.Opt[X]` ([TypeMapper.optReturn]) has the Go results `(X, bool)` instead: the value (the zero `X` for null) and whether there is one,
 * as Go's comma-ok. `rt.Opt[X]` as a result is a 40-byte struct that Go returns through memory and copies again on every `Value()`; two results come back
 * in registers (measured in the ticket: the callee from 60 to 19 instructions, its callers 13 to 15 fewer).
 *
 * The rule reads the declaration and the roots it overrides (as [PairResults] does, P-349): [TypeMapper.optReturn] already makes every override follow the
 * members it overrides, and the roots must qualify too, so every implementation of an interface method has the same Go signature in every compilation.
 * Not: an accessor (a property's getter keeps the Opt of its field), an `operator` (the conventions call it in shapes of their own), an `inline` function, a
 * `suspend` one, a `@Throws` one (its wrapper returns `(T, error)`, P-39), a stub or intrinsic. A lambda, a local function and a member of a `fun interface`
 * have no Opt result to begin with ([TypeMapper.optReturn]).
 *
 * The expression form of a call stays the Opt: `rt.MakeOpt(f())` (the codegen), so that every use of the `X?` works as before; the uses that do not need it
 * read the results directly (`b, ok := f()` of a local read only by null tests and smart casts, `return f()`, the call as a statement). Stateless.
 */
object OptResults {
    /** True when [f] has the Go results `(X, bool)` for its `X?` result. */
    fun of(f: IrFunction): Boolean {
        if (f !is IrSimpleFunction || !TypeMapper.optReturn(f)) return false
        return qualifies(f) && PairResults.roots(f).all(::qualifies)
    }

    private fun qualifies(f: IrSimpleFunction): Boolean =
        f.origin != GoktOrigins.INITIALIZER && !f.isInline && !f.isSuspend && !f.isOperator && !f.isExternal && f.correspondingPropertySymbol == null && Builtins.intrinsic(f) == null && GoStub.ofFunction(f) == null &&
            f.annotations.none { it.type.classFqName?.asString() == "kotlin.Throws" }
}
