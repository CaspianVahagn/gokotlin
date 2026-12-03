package kotlin

import kotlin.contracts.contract

/**
 * Preconditions (S2-09): ordinary Kotlin `inline` functions over `throw`, inlined by the backend; no Go function exists for them. The
 * exception is raised at the call site (`//line` of the call), and the lazy message is evaluated only on failure. The messages are Kotlin's.
 */

/** Throws [IllegalArgumentException] when [value] is false. */
public inline fun require(value: Boolean) {
    contract { returns() implies value }
    if (!value) {
        throw IllegalArgumentException("Failed requirement.")
    }
}

/** Throws [IllegalArgumentException] with the text of [lazyMessage] when [value] is false. */
public inline fun require(value: Boolean, lazyMessage: () -> Any) {
    contract { returns() implies value }
    if (!value) {
        throw IllegalArgumentException(lazyMessage().toString())
    }
}

/** Throws [IllegalArgumentException] when [value] is null; otherwise the value itself. */
public inline fun <T : Any> requireNotNull(value: T?): T {
    contract { returns() implies (value != null) }
    if (value == null) {
        throw IllegalArgumentException("Required value was null.")
    }
    return value
}

/** Throws [IllegalArgumentException] with the text of [lazyMessage] when [value] is null; otherwise the value itself. */
public inline fun <T : Any> requireNotNull(value: T?, lazyMessage: () -> Any): T {
    contract { returns() implies (value != null) }
    if (value == null) {
        throw IllegalArgumentException(lazyMessage().toString())
    }
    return value
}

/** Throws [IllegalStateException] when [value] is false. */
public inline fun check(value: Boolean) {
    contract { returns() implies value }
    if (!value) {
        throw IllegalStateException("Check failed.")
    }
}

/** Throws [IllegalStateException] with the text of [lazyMessage] when [value] is false. */
public inline fun check(value: Boolean, lazyMessage: () -> Any) {
    contract { returns() implies value }
    if (!value) {
        throw IllegalStateException(lazyMessage().toString())
    }
}

/** Throws [IllegalStateException] when [value] is null; otherwise the value itself. */
public inline fun <T : Any> checkNotNull(value: T?): T {
    contract { returns() implies (value != null) }
    if (value == null) {
        throw IllegalStateException("Required value was null.")
    }
    return value
}

/** Throws [IllegalStateException] with the text of [lazyMessage] when [value] is null; otherwise the value itself. */
public inline fun <T : Any> checkNotNull(value: T?, lazyMessage: () -> Any): T {
    contract { returns() implies (value != null) }
    if (value == null) {
        throw IllegalStateException(lazyMessage().toString())
    }
    return value
}

/** Throws [IllegalStateException] carrying [message]. */
public inline fun error(message: Any): Nothing = throw IllegalStateException(message.toString())

/** Throws [NotImplementedError]: a placeholder for code that is not written yet. */
public inline fun TODO(): Nothing = throw NotImplementedError("An operation is not implemented.")

/** Throws [NotImplementedError] with [reason] after the standard text. */
public inline fun TODO(reason: String): Nothing = throw NotImplementedError("An operation is not implemented: " + reason)
