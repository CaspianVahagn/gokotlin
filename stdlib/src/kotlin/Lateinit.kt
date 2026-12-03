package kotlin

import kotlin.reflect.KProperty0

/**
 * `::x.isInitialized` of a `lateinit` member (P-09, Q85) or of a top-level `lateinit` property (P-21, Q193): the backend replaces the call by the test of the
 * property's Go field (`x_ != nil`, or the flag field `xSet`), or by `x.IsSet()` of the top-level holder `rt.Lateinit`; the body is never run.
 */
public val KProperty0<*>.isInitialized: Boolean
    get() = throw NotImplementedError("isInitialized is replaced by the backend")
