@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin

import gokotlin.internal.GoIntrinsic

/**
 * `val x by lazy { ... }` (S3-16): the Go `*rt.Lazy[T]` of rt/lazy.go. Its value is read through `Get`, which runs the initialiser on the first
 * read and keeps the result (the mutex of rt makes the first read safe for concurrent readers, as Kotlin's default mode does).
 */
public interface Lazy<out T> {
    @get:GoIntrinsic("\$0.Get()")
    val value: T
}

/** `lazy(initializer)`: a Lazy whose value is the result of [initializer], computed by the first read. */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.NewLazy(\$0)")
public fun <T> lazy(initializer: () -> T): Lazy<T>

/**
 * The delegate operator of `val x by lazy`: `x` reads the Lazy's value. The codegen never calls it: DelegationLowering reads the value directly
 * (the property reference argument `property` has no Go form).
 */
public operator fun <T> Lazy<T>.getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): T = value
