@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin

import gokotlin.internal.GoIntrinsic

// The exception classes (S4-01, ADR-0006). They are not compiled: each is the hand-written Go interface of the same name in `rt`
// (`rt.Exception`, ...), with a struct `rt.ExceptionBase` that the user's subclasses embed. The constructors are `@GoIntrinsic` calls of the
// `rt.NewX` functions; a user subclass calls `rt.InitThrowable` for its superclass (the backend, `ClassCodegen`). `message`, `cause`,
// `printStackTrace()` and `stackTraceToString()` are methods / functions of `rt`. Keep this file, `rt/throwable.go` and
// `TypeMapper.EXCEPTIONS` in step.

public open class Throwable {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewThrowable(nil, nil)")
    public constructor()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewThrowable(\$0, nil)")
    public constructor(message: String?)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewThrowable(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewThrowableCause(\$0)")
    public constructor(cause: Throwable?)

    @get:GoIntrinsic("\$0.Message()")
    public open val message: String?

    @get:GoIntrinsic("\$0.Cause()")
    public open val cause: Throwable?

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.PrintStackTrace(\$0)", statement = true)
    public fun printStackTrace()

    /** Records [exception] as suppressed by this one (S4-04): the close failure of `use` when the body failed too. */
    @GoIntrinsic("\$0.AddSuppressed(\$1)", statement = true)
    public fun addSuppressed(exception: Throwable)

    /** The exceptions added by [addSuppressed], in order. */
    @get:GoIntrinsic("\$0.Suppressed()")
    public val suppressed: Array<Throwable>
}

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.StackTraceToString(\$0)")
public fun Throwable.stackTraceToString(): String
