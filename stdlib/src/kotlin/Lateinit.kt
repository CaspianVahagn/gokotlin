package kotlin

import kotlin.reflect.KProperty0

/**
 * `::x.isInitialized` of a `lateinit` member (P-09, Q85): the backend replaces the call by the test of the property's Go field (`x_ != nil`, or the flag
 * field `xSet`); the body is never run.
 */
public val KProperty0<*>.isInitialized: Boolean
    get() = throw NotImplementedError("isInitialized is replaced by the backend")
