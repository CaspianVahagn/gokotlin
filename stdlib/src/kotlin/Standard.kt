@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin

import gokotlin.internal.GoIntrinsic

/** Scope functions and `repeat` (S2-01 / S2-02): ordinary Kotlin `inline` functions, inlined by the backend; no Go function exists for them. */

public inline fun repeat(times: Int, action: (Int) -> Unit) {
    for (index in 0 until times) {
        action(index)
    }
}

public inline fun <T, R> T.let(block: (T) -> R): R = block(this)

public inline fun <T, R> T.run(block: T.() -> R): R = block()

public inline fun <R> run(block: () -> R): R = block()

public inline fun <T, R> with(receiver: T, block: T.() -> R): R = receiver.block()

/** Context parameters (P-810): `context(log) { work() }` hands the values to the functions of the block that ask for one; `contextOf<Log>()` is the value itself. */
public inline fun <T, R> context(with: T, block: context(T) () -> R): R = block(with)

public inline fun <A, B, R> context(a: A, b: B, block: context(A, B) () -> R): R = block(a, b)

public inline fun <A, B, C, R> context(a: A, b: B, c: C, block: context(A, B, C) () -> R): R = block(a, b, c)

public inline fun <A, B, C, D, R> context(a: A, b: B, c: C, d: D, block: context(A, B, C, D) () -> R): R = block(a, b, c, d)

public inline fun <A, B, C, D, E, R> context(a: A, b: B, c: C, d: D, e: E, block: context(A, B, C, D, E) () -> R): R = block(a, b, c, d, e)

public inline fun <A, B, C, D, E, F, R> context(a: A, b: B, c: C, d: D, e: E, f: F, block: context(A, B, C, D, E, F) () -> R): R = block(a, b, c, d, e, f)

context(context: A)
public inline fun <A> contextOf(): A = context

public inline fun <T> T.apply(block: T.() -> Unit): T {
    block()
    return this
}

public inline fun <T> T.also(block: (T) -> Unit): T {
    block(this)
    return this
}

public inline fun <T> T.takeIf(predicate: (T) -> Boolean): T? = if (predicate(this)) this else null

public inline fun <T> T.takeUnless(predicate: (T) -> Boolean): T? = if (!predicate(this)) this else null

/** `x.toString()` of a nullable value: "null" for null. The member of a non-null value wins, so this is only the call on an `Any?`, an `Int?`, a `T` ... (P-462, Q1180). */
@Suppress("EXTENSION_SHADOWED_BY_MEMBER")
public inline fun Any?.toString(): String = "$this"

/** `s + x` of a nullable `String` (P-725): a null on either side is "null". The member of a non-null `String` wins, so `+` of a `String` stays as it is. */
public inline operator fun String?.plus(other: Any?): String = "$this$other"

/** `x.hashCode()` of a nullable value: 0 for null (P-481). As for `toString`, the member of a non-null value wins. */
@Suppress("EXTENSION_SHADOWED_BY_MEMBER")
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.HashCode(\$0)")
public fun Any?.hashCode(): Int
