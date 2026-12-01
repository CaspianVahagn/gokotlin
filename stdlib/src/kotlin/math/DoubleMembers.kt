@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin

import gokotlin.internal.GoIntrinsic

// `Double.isNaN()` and `Double.isInfinite()` are members in Kotlin; `Primitives.kt` declares the class without them, so they are extensions
// in package `kotlin` (visible without an import, as the members are).

@GoIntrinsic("math.IsNaN(\$0)")
public fun Double.isNaN(): Boolean

/** True for both infinities. */
@GoIntrinsic("math.IsInf(\$0, 0)")
public fun Double.isInfinite(): Boolean
