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

    /** True once the value is computed (P-874). Asking, and the text of a Lazy, never run the initialiser. */
    @GoIntrinsic("\$0.IsInitialized()")
    fun isInitialized(): Boolean
}

/**
 * The modes of `lazy(mode, initializer)` (S3-28): a Go named int in rt/lazy.go (`rt.LazyThreadSafetyMode`, the entries `rt.LazyThreadSafetyModeNone`
 * ...), not generated code. The ordinals are Kotlin's.
 */
public enum class LazyThreadSafetyMode { SYNCHRONIZED, PUBLICATION, NONE }

/** `lazy(initializer)`: a Lazy whose value is the result of [initializer], computed by the first read. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewLazy(\$0)")
public fun <T> lazy(initializer: () -> T): Lazy<T>

/** `lazy(NONE, init)` makes the unlocked Lazy (rt.NewLazyUnsynchronized); the other modes make the locked one, as `lazy(init)` does (PUBLICATION is stronger). */
public inline fun <T> lazy(mode: LazyThreadSafetyMode, noinline initializer: () -> T): Lazy<T> =
    if (mode == LazyThreadSafetyMode.NONE) lazyUnsynchronized(initializer) else lazy(initializer)

/** The unlocked Lazy of `lazy(NONE, init)`: the one call of the inline `lazy` above (rt.NewLazyUnsynchronized, S3-24). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewLazyUnsynchronized(\$0)")
public fun <T> lazyUnsynchronized(initializer: () -> T): Lazy<T>

/** `lazyOf(value)`: a Lazy that has its value already, so it is initialised from the start and prints the value (P-878). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.LazyOf[\$T0](\$0)")
public fun <T> lazyOf(value: T): Lazy<T>

/**
 * The delegate operator of `val x by lazy`: `x` reads the Lazy's value. The codegen never calls it: DelegationLowering reads the value directly
 * (the property reference argument `property` has no Go form).
 */
public operator fun <T> Lazy<T>.getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): T = value
