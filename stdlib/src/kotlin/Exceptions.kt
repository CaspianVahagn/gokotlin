@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin

import gokotlin.internal.GoIntrinsic

// See Throwable.kt.

public open class Exception : Throwable {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class Error : Throwable {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewError(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewError(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewError(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewErrorCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class RuntimeException : Exception {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewRuntimeException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewRuntimeException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewRuntimeException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewRuntimeExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class IllegalArgumentException : RuntimeException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewIllegalArgumentException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewIllegalArgumentException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewIllegalArgumentException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewIllegalArgumentExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class NumberFormatException : IllegalArgumentException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNumberFormatException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNumberFormatException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNumberFormatException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNumberFormatExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class IllegalStateException : RuntimeException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewIllegalStateException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewIllegalStateException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewIllegalStateException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewIllegalStateExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class NullPointerException : RuntimeException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNullPointerException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNullPointerException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNullPointerException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNullPointerExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class IndexOutOfBoundsException : RuntimeException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewIndexOutOfBoundsException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewIndexOutOfBoundsException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewIndexOutOfBoundsException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewIndexOutOfBoundsExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class ArithmeticException : RuntimeException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewArithmeticException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewArithmeticException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewArithmeticException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewArithmeticExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class ClassCastException : RuntimeException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewClassCastException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewClassCastException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewClassCastException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewClassCastExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class UnsupportedOperationException : RuntimeException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewUnsupportedOperationException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewUnsupportedOperationException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewUnsupportedOperationException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewUnsupportedOperationExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class NoSuchElementException : RuntimeException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNoSuchElementException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNoSuchElementException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNoSuchElementException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNoSuchElementExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

/** Thrown by the read of a `lateinit` property before its first write (P-09, Q85). */
/** Resolves, and a program can throw and catch its own (P-872). Nothing in gokt throws one: a collection that is changed while it is walked is no error in Go. */
public open class ConcurrentModificationException : RuntimeException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewConcurrentModificationException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewConcurrentModificationException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewConcurrentModificationException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewConcurrentModificationExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

/** Thrown by the read of a `lateinit` property before its first write (P-09, Q85). */
public open class UninitializedPropertyAccessException : RuntimeException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewUninitializedPropertyAccessException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewUninitializedPropertyAccessException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewUninitializedPropertyAccessException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewUninitializedPropertyAccessExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

/** Thrown by the `else` that the frontend adds to a `when` that is exhaustive only through an earlier `return` (P-261, GK-104). */
public open class NoWhenBranchMatchedException : RuntimeException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNoWhenBranchMatchedException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNoWhenBranchMatchedException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNoWhenBranchMatchedException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNoWhenBranchMatchedExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

/** The JVM's base of the errors about a class that cannot be used (P-21, Q192). */
public open class LinkageError : Error {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewLinkageError(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewLinkageError(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewLinkageError(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewLinkageErrorCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

/** What the first use of a class sees when its initialiser (a companion's or an object's) threw an exception: the exception is the cause (P-21, Q192). */
public open class ExceptionInInitializerError : LinkageError {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewExceptionInInitializerError(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewExceptionInInitializerError(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewExceptionInInitializerErrorCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

/** What a use of a class sees after its initialiser failed: the class is not initialised again (P-21, Q192). */
public open class NoClassDefFoundError : LinkageError {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNoClassDefFoundError(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNoClassDefFoundError(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNoClassDefFoundError(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNoClassDefFoundErrorCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

/** `TODO()` (S2-09): a placeholder that is not implemented yet. */
public open class NotImplementedError : Error {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNotImplementedErrorDefault()")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNotImplementedError(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNotImplementedError(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewNotImplementedErrorCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

/** The failure of a `kotlin.test` assertion (P-45): an `Error`, so a `catch (e: Exception)` does not swallow it. */
public open class AssertionError : Error {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewAssertionError(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewAssertionError(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewAssertionError(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewAssertionErrorCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

/**
 * A Go `error` seen as an exception (S4-03, S5); it is made by the runtime, not by Kotlin code. [err] is the Go error itself (a Go value of
 * type `error`, typed `Any` here); `cause` is null, the error is not a Throwable.
 */
public open class GoError private constructor() : Exception(), GoErrorValue {
    @get:GoIntrinsic("\$0.Err()")
    public val err: Any

    /** The text of the Go error (`err.Error()`), never null (P-318, RW-12): a `GoError` is made from a non-nil `error`. */
    @get:GoIntrinsic("\$0.Err().Error()")
    public override val message: String
}

/**
 * What a Go function takes for its parameter of the type `error` (P-868): a [GoError], or a value of a Go type that implements `error` (`syscall.Errno`, `*fs.PathError`), whose
 * stub has this supertype. A class of the program cannot implement it; an exception that is thrown to Go needs nothing.
 */
public interface GoErrorValue

/** The Go error as the exception that Kotlin throws, assigns or returns where a [GoError] is expected (`failure.err = ENOENT.asGoError()`). */
public inline fun GoErrorValue.asGoError(): GoError = gokotlin.internal.wrapGoError(this)
