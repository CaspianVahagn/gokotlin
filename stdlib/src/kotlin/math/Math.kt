@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin.math

import gokotlin.internal.GoIntrinsic

// `kotlin.math` (S2-10): the Double functions are Go `math` calls, the Int / Long ones are Go builtins or inline expressions. Kotlin's
// `round` rounds half to even, as Go's `math.RoundToEven` does (not `math.Round`, which rounds half away from zero).
// `Float` overloads are not provided (no Float functions in this stage).

@get:GoIntrinsic("(math.Pi)")
public val PI: Double

@get:GoIntrinsic("(math.E)")
public val E: Double

@GoIntrinsic("math.Abs(\$0)")
public fun abs(x: Double): Double

/** The absolute value; `abs` of the smallest `Int` is the smallest `Int` again (two's complement, as in Kotlin). */
public inline fun abs(x: Int): Int = if (x < 0) -x else x

/** The absolute value; `abs` of the smallest `Long` is the smallest `Long` again, as in Kotlin. */
public inline fun abs(x: Long): Long = if (x < 0L) -x else x

@GoIntrinsic("math.Sqrt(\$0)")
public fun sqrt(x: Double): Double

@GoIntrinsic("math.Pow(\$0, \$1)")
public fun Double.pow(x: Double): Double

/** `x.pow(n)` with an `Int` exponent: the exponent is converted to `float64`. */
@GoIntrinsic("math.Pow(\$0, float64(\$1))")
public fun Double.pow(n: Int): Double

@GoIntrinsic("math.Floor(\$0)")
public fun floor(x: Double): Double

@GoIntrinsic("math.Ceil(\$0)")
public fun ceil(x: Double): Double

/** Rounds to the nearest integer, a tie goes to the even neighbour (`round(2.5) == 2.0`, `round(3.5) == 4.0`). */
@GoIntrinsic("math.RoundToEven(\$0)")
public fun round(x: Double): Double

@GoIntrinsic("math.Sin(\$0)")
public fun sin(x: Double): Double

@GoIntrinsic("math.Cos(\$0)")
public fun cos(x: Double): Double

@GoIntrinsic("math.Tan(\$0)")
public fun tan(x: Double): Double

@GoIntrinsic("math.Atan2(\$0, \$1)")
public fun atan2(y: Double, x: Double): Double

/** The natural logarithm (Kotlin `ln`). */
@GoIntrinsic("math.Log(\$0)")
public fun ln(x: Double): Double

@GoIntrinsic("math.Log10(\$0)")
public fun log10(x: Double): Double

@GoIntrinsic("math.Exp(\$0)")
public fun exp(x: Double): Double

@GoIntrinsic("math.Hypot(\$0, \$1)")
public fun hypot(x: Double, y: Double): Double

/** -1.0, 0.0 or 1.0 by the sign; NaN and the signed zeros are returned unchanged, as in Kotlin. */
public inline fun sign(x: Double): Double = if (x > 0.0) 1.0 else if (x < 0.0) -1.0 else x

// `min` / `max` of numbers are Go's builtins (Go 1.21). For `Double` a NaN operand gives NaN in both, and -0.0 is less than 0.0.
@GoIntrinsic("min(\$0, \$1)")
public fun min(a: Int, b: Int): Int

@GoIntrinsic("max(\$0, \$1)")
public fun max(a: Int, b: Int): Int

@GoIntrinsic("min(\$0, \$1)")
public fun min(a: Long, b: Long): Long

@GoIntrinsic("max(\$0, \$1)")
public fun max(a: Long, b: Long): Long

@GoIntrinsic("min(\$0, \$1)")
public fun min(a: Double, b: Double): Double

@GoIntrinsic("max(\$0, \$1)")
public fun max(a: Double, b: Double): Double
