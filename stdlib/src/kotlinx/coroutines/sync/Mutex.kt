@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlinx.coroutines.sync

import gokotlin.internal.GoIntrinsic

// Mutex and withLock (ADR-0029 section 8, P-32). The Go `*sync.Mutex` is the lock: `lock()` is not cancellable (ADR-0029 Open decision 7, as decided),
// it blocks the goroutine until the lock is free. Not reentrant, as in Kotlin. Semaphore is not declared.

/**
 * A mutual exclusion lock: the Go `*sync.Mutex` (TypeMapper, as `WaitGroup` is a `*sync.WaitGroup`). Prefer [withLock], which unlocks on every way out
 * of the block; a [lock] without an [unlock] keeps the lock for good.
 */
public class Mutex {
    @GoIntrinsic("new(sync.Mutex)")
    public constructor()

    /** `Mutex(locked = true)`: a lock that is held from the start (P-135, Q267). The `owner` parameters of kotlinx are not declared: they only serve its reentrancy check. */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewMutexLocked(\$0)")
    public constructor(locked: Boolean)

    /** Waits until the lock is free and takes it. Not cancellable: a coroutine waiting here is not woken by its cancellation (ADR-0029, deviation). */
    @GoIntrinsic("\$0.Lock()", statement = true)
    public suspend fun lock()

    /** Releases the lock. Unlocking a lock that is not held is a fatal error (as the Go `sync.Mutex`), not an exception. */
    @GoIntrinsic("\$0.Unlock()", statement = true)
    public fun unlock()

    /** Takes the lock if it is free and returns true; returns false at once otherwise. */
    @GoIntrinsic("\$0.TryLock()")
    public fun tryLock(): Boolean

    /** Whether the lock is held (by any coroutine), a snapshot: another coroutine may take or release it at once. */
    @get:GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.MutexIsLocked(\$0)")
    public val isLocked: Boolean
        get() = throw NotImplementedError("intrinsic")
}

/**
 * Runs [action] while holding this lock and returns its result: `lock()`, the block, `unlock()`, also when the block throws or returns from the function
 * (a `return` or `break` out of the block leaves the lock released). Inline, so the output has no call to `withLock`: the lock and the unlock are
 * the lowering of `try` / `finally` around the block (as `use`).
 */
public suspend inline fun <T> Mutex.withLock(action: () -> T): T {
    lock()
    try {
        return action()
    } finally {
        unlock()
    }
}
