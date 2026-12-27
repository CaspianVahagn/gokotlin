@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin

import gokotlin.internal.GoIntrinsic

/**
 * `Result<T>` (S4-05): the Go struct `rt.Result[T]` of rt/result.go, used through a pointer; a class that is declared here with intrinsic members
 * (like `Pair`, ADR-0007). The extensions below are inline, so the Go code has no closure beyond the try of `runCatching`.
 */
public class Result<out T> private constructor() {
    @get:GoIntrinsic("\$0.IsFailure()")
    public val isFailure: Boolean

    @get:GoIntrinsic("!\$0.IsFailure()")
    public val isSuccess: Boolean

    /** The value of a success (the zero value of a failure). Not in Kotlin's API: the inline extensions below read it (no `@PublishedApi` here). */
    @get:GoIntrinsic("\$0.Value()")
    public val value: T

    /** The exception of a failure; read only after [isFailure] (a success has a nil one). Not in Kotlin's API: the inline extensions below read it. */
    @get:GoIntrinsic("\$0.Exception()")
    public val failure: Throwable

    @GoIntrinsic("\$0.String()")
    public override fun toString(): String

    /** Equal values, or equal exceptions of two failures (P-715), as of Kotlin's value class. */
    @GoIntrinsic("\$0.Equals(\$1)")
    public override fun equals(other: Any?): Boolean

    @GoIntrinsic("\$0.HashCode()")
    public override fun hashCode(): Int

    public companion object {
        /** A success of [value]. */
        @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ResultSuccess[\$T0](\$0)")
        public fun <T> success(value: T): Result<T>

        /** A failure of [exception]: the same exception object, `getOrThrow` throws it again. */
        @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ResultFailure[\$T0](\$0)")
        public fun <T> failure(exception: Throwable): Result<T>
    }
}

/** The success of [value] (what `Result.success` is; the inline functions below call it, a companion member is not inlined). Not in Kotlin's API. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ResultSuccess[\$T0](\$0)")
public fun <T> resultSuccess(value: T): Result<T>

/** The failure of [exception] (what `Result.failure` is; see [resultSuccess]). Not in Kotlin's API. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ResultFailure[\$T0](\$0)")
public fun <T> resultFailure(exception: Throwable): Result<T>

/** Calls [block] and wraps its value in a success, or the exception it throws in a failure: a `try` of the block. */
public inline fun <R> runCatching(block: () -> R): Result<R> {
    try {
        return resultSuccess(block())
    } catch (e: Throwable) {
        return resultFailure(e)
    }
}

/** Calls [block] with the receiver and wraps the value in a success, or the exception it throws in a failure. */
public inline fun <T, R> T.runCatching(block: T.() -> R): Result<R> {
    try {
        return resultSuccess(this.block())
    } catch (e: Throwable) {
        return resultFailure(e)
    }
}

/** The value of a success, null for a failure. */
public inline fun <T> Result<T>.getOrNull(): T? = if (isFailure) null else value

/** The exception of a failure, null for a success. */
public inline fun <T> Result<T>.exceptionOrNull(): Throwable? = if (isFailure) failure else null

/** The value of a success; throws the exception of a failure (the same object). */
public inline fun <T> Result<T>.getOrThrow(): T {
    if (isFailure) throw failure
    return value
}

/** The value of a success, or [onFailure] applied to the exception of a failure. */
public inline fun <R, T : R> Result<T>.getOrElse(onFailure: (exception: Throwable) -> R): R = if (isFailure) onFailure(failure) else value

/** The value of a success, or [defaultValue] for a failure. */
public inline fun <R, T : R> Result<T>.getOrDefault(defaultValue: R): R = if (isFailure) defaultValue else value

/** [onSuccess] applied to the value of a success, or [onFailure] to the exception of a failure. */
public inline fun <R, T> Result<T>.fold(onSuccess: (value: T) -> R, onFailure: (exception: Throwable) -> R): R =
    if (isFailure) onFailure(failure) else onSuccess(value)

/** A success of [transform] applied to the value, or the failure unchanged. */
public inline fun <R, T> Result<T>.map(transform: (value: T) -> R): Result<R> =
    if (isFailure) resultFailure(failure) else resultSuccess(transform(value))

/** Like [map], but an exception that [transform] throws makes a failure. */
public inline fun <R, T> Result<T>.mapCatching(transform: (value: T) -> R): Result<R> {
    if (isFailure) return resultFailure(failure)
    try {
        return resultSuccess(transform(value))
    } catch (x: Throwable) {
        return resultFailure(x)
    }
}

/** [action] applied to the value of a success; the result is this one. */
public inline fun <T> Result<T>.onSuccess(action: (value: T) -> Unit): Result<T> {
    if (isSuccess) action(value)
    return this
}

/** [action] applied to the exception of a failure; the result is this one. */
public inline fun <T> Result<T>.onFailure(action: (exception: Throwable) -> Unit): Result<T> {
    if (isFailure) action(failure)
    return this
}

/** The value of a success, or the value of [transform] applied to the exception of a failure. */
public inline fun <R, T : R> Result<T>.recover(transform: (exception: Throwable) -> R): Result<R> =
    if (isFailure) resultSuccess(transform(failure)) else resultSuccess(value)
