@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin

import gokotlin.internal.GoIntrinsic

// Interop intrinsics (S5-05, docs/spec/06-go-interop.md). Package `kotlin`, so that they are visible without an import as in the spec table.

/**
 * A Go pointer `*T` (TypeMapper). It is only a type: [ptr] makes one from a variable, [deref] reads it and [set] writes through it.
 */
public class Ptr<T>

/** `ptr(x)` is `&x`: the address of a variable (a local or a parameter; IrToGo rejects any other argument). */
@GoIntrinsic("&\$0")
public fun <T> ptr(x: T): Ptr<T>

/** `deref(p)` is `*p`; a nil pointer panics with Go's nil-dereference error. */
@GoIntrinsic("*\$0")
public fun <T> deref(p: Ptr<T>): T

/** `p.set(v)` is `*p = v`, the write through the pointer (a statement). */
@GoIntrinsic("\$1", into = "*\$0")
public fun <T> Ptr<T>.set(value: T)

/**
 * P-289 (ADR-0050, spec 08 X5): Go's zero value of [T], for a target that Go fills: `var v = zeroValue<T>()` is `var v T` (`0`, `""`, `false`, a nil slice or map,
 * `nil` for a nullable type), so `unmarshal(b, ptr(v))` is `json.Unmarshal(b, &v)`. A Go struct is the zero struct `&pkg.T{}` (what `T()` makes). [T] is reified:
 * every call is resolved at an inlined call site, where IrToGo checks the type. A class of the program is reported (its Go zero value is a nil pointer, and an object
 * that Go allocates skips the constructor, its defaults and `init`; pass an instance instead), as is a type whose Go zero value is no Kotlin value of it (an interface,
 * a function type, `Any`, a `MutableList` / `MutableMap` / `MutableSet`, an array). IrToGo emits the call (no body).
 */
public inline fun <reified T> zeroValue(): T

/**
 * `defer { … }` is the Go `defer func() { … }()` (S5-05). The lambda is a literal, not a value: IrToGo emits the statement, and runs the body at the end
 * of the enclosing function (in LIFO order). The arguments of the calls in the body are evaluated when the body runs, not when `defer` is reached.
 */
public fun defer(block: () -> Unit): Unit

/** `go { … }` is the Go `go func() { … }()` (S5-05): the body runs in a new goroutine. A statement, like [defer]. */
public fun go(block: () -> Unit): Unit
