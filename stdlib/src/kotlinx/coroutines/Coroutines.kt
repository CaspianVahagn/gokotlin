@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlinx.coroutines

import gokotlin.internal.GoIntrinsic

// Coroutines on goroutines (ADR-0029, P-27). A `suspend` function is a Go function with `ctx context.Context` first (TypeMapper, IrToGo); there is no
// state machine and no `Continuation`. The names are those of the kotlinx.coroutines library, written here in Kotlin with calls into `rt`.
// This file is the representation only: the builders (`launch`, `async`, `coroutineScope`), cancellation, channels and `Flow` come with P-28 to P-33.

/**
 * The scope of a coroutine: the Go `*rt.Scope` (TypeMapper, as `Lazy` is a `*rt.Lazy`). The receiver of the block of [runBlocking]; nothing can be
 * written in a block that needs more of it yet.
 */
public interface CoroutineScope

/**
 * Runs [block] on the calling goroutine in a new root scope and returns its result when the block has returned: `rt.RunBlocking(func(ctx context.Context,
 * this *rt.Scope) T { … })`. The bridge from non-suspend code to `suspend` functions, and what `suspend fun main` is as well (`rt.RunMain`).
 * An exception that the block throws is thrown here.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RunBlocking(\$0)", unitTarget = "`github.com/CaspianVahagn/gokotlin/rt`.RunBlockingUnit(\$0)")
public fun <T> runBlocking(block: suspend CoroutineScope.() -> T): T
