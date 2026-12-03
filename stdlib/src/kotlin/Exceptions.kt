@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin

import gokotlin.internal.GoIntrinsic

// See Throwable.kt.

public open class Exception : Throwable {
    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class Error : Throwable {
    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewError(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewError(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewError(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewErrorCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class RuntimeException : Exception {
    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewRuntimeException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewRuntimeException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewRuntimeException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewRuntimeExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class IllegalArgumentException : RuntimeException {
    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewIllegalArgumentException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewIllegalArgumentException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewIllegalArgumentException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewIllegalArgumentExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class NumberFormatException : IllegalArgumentException {
    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNumberFormatException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNumberFormatException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNumberFormatException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNumberFormatExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class IllegalStateException : RuntimeException {
    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewIllegalStateException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewIllegalStateException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewIllegalStateException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewIllegalStateExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class NullPointerException : RuntimeException {
    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNullPointerException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNullPointerException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNullPointerException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNullPointerExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class IndexOutOfBoundsException : RuntimeException {
    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewIndexOutOfBoundsException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewIndexOutOfBoundsException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewIndexOutOfBoundsException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewIndexOutOfBoundsExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class ArithmeticException : RuntimeException {
    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewArithmeticException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewArithmeticException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewArithmeticException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewArithmeticExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class ClassCastException : RuntimeException {
    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewClassCastException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewClassCastException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewClassCastException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewClassCastExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class UnsupportedOperationException : RuntimeException {
    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewUnsupportedOperationException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewUnsupportedOperationException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewUnsupportedOperationException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewUnsupportedOperationExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

public open class NoSuchElementException : RuntimeException {
    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNoSuchElementException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNoSuchElementException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNoSuchElementException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNoSuchElementExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

/** Thrown by the read of a `lateinit` property before its first write (P-09, Q85). */
public open class UninitializedPropertyAccessException : RuntimeException {
    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewUninitializedPropertyAccessException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewUninitializedPropertyAccessException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewUninitializedPropertyAccessException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewUninitializedPropertyAccessExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

/** `TODO()` (S2-09): a placeholder that is not implemented yet. */
public open class NotImplementedError : Error {
    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNotImplementedErrorDefault()")
    public constructor() : super()

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNotImplementedError(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNotImplementedError(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/caspian/gokotlin/rt`.NewNotImplementedErrorCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

/**
 * A Go `error` seen as an exception (S4-03, S5); it is made by the runtime, not by Kotlin code. [err] is the Go error itself (a Go value of
 * type `error`, typed `Any` here); `cause` is null, the error is not a Throwable.
 */
public open class GoError private constructor() : Exception() {
    @get:GoIntrinsic("\$0.Err()")
    public val err: Any
}
