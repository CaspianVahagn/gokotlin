@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin.math

import gokotlin.internal.GoIntrinsic

// `kotlin.math` (S2-10): the Double functions are Go `math` calls, the Int / Long ones are Go builtins or inline expressions. Kotlin's
// `round` rounds half to even, as Go's `math.RoundToEven` does (not `math.Round`, which rounds half away from zero).
// The `Float` overloads (P-437, EV-015) are the same functions on `float32`: the Go `math` call on the `float64` of the operand, converted back.

@get:GoIntrinsic("(math.Pi)")
public val PI: Double

@get:GoIntrinsic("(math.E)")
public val E: Double

@GoIntrinsic("math.Abs(\$0)")
public fun abs(x: Double): Double

@GoIntrinsic("float32(math.Abs(float64(\$0)))")
public fun abs(x: Float): Float

/** The absolute value; `abs` of the smallest `Int` is the smallest `Int` again (two's complement, as in Kotlin). */
public inline fun abs(x: Int): Int = if (x < 0) -x else x

/** The absolute value; `abs` of the smallest `Long` is the smallest `Long` again, as in Kotlin. */
public inline fun abs(x: Long): Long = if (x < 0L) -x else x

@GoIntrinsic("math.Sqrt(\$0)")
public fun sqrt(x: Double): Double

@GoIntrinsic("float32(math.Sqrt(float64(\$0)))")
public fun sqrt(x: Float): Float

@GoIntrinsic("math.Pow(\$0, \$1)")
public fun Double.pow(x: Double): Double

/** `x.pow(n)` with an `Int` exponent: the exponent is converted to `float64`. */
@GoIntrinsic("math.Pow(\$0, float64(\$1))")
public fun Double.pow(n: Int): Double

@GoIntrinsic("float32(math.Pow(float64(\$0), float64(\$1)))")
public fun Float.pow(x: Float): Float

@GoIntrinsic("float32(math.Pow(float64(\$0), float64(\$1)))")
public fun Float.pow(n: Int): Float

@GoIntrinsic("math.Floor(\$0)")
public fun floor(x: Double): Double

@GoIntrinsic("float32(math.Floor(float64(\$0)))")
public fun floor(x: Float): Float

@GoIntrinsic("math.Ceil(\$0)")
public fun ceil(x: Double): Double

@GoIntrinsic("float32(math.Ceil(float64(\$0)))")
public fun ceil(x: Float): Float

/** Rounds to the nearest integer, a tie goes to the even neighbour (`round(2.5) == 2.0`, `round(3.5) == 4.0`). */
@GoIntrinsic("math.RoundToEven(\$0)")
public fun round(x: Double): Double

/** As the `Double` form, on a `Float`. */
@GoIntrinsic("float32(math.RoundToEven(float64(\$0)))")
public fun round(x: Float): Float

@GoIntrinsic("math.Sin(\$0)")
public fun sin(x: Double): Double

@GoIntrinsic("float32(math.Sin(float64(\$0)))")
public fun sin(x: Float): Float

@GoIntrinsic("math.Cos(\$0)")
public fun cos(x: Double): Double

@GoIntrinsic("float32(math.Cos(float64(\$0)))")
public fun cos(x: Float): Float

@GoIntrinsic("math.Tan(\$0)")
public fun tan(x: Double): Double

@GoIntrinsic("float32(math.Tan(float64(\$0)))")
public fun tan(x: Float): Float

@GoIntrinsic("math.Atan2(\$0, \$1)")
public fun atan2(y: Double, x: Double): Double

@GoIntrinsic("float32(math.Atan2(float64(\$0), float64(\$1)))")
public fun atan2(y: Float, x: Float): Float

@GoIntrinsic("math.Asin(\$0)")
public fun asin(x: Double): Double

@GoIntrinsic("float32(math.Asin(float64(\$0)))")
public fun asin(x: Float): Float

@GoIntrinsic("math.Acos(\$0)")
public fun acos(x: Double): Double

@GoIntrinsic("float32(math.Acos(float64(\$0)))")
public fun acos(x: Float): Float

@GoIntrinsic("math.Atan(\$0)")
public fun atan(x: Double): Double

@GoIntrinsic("float32(math.Atan(float64(\$0)))")
public fun atan(x: Float): Float

@GoIntrinsic("math.Sinh(\$0)")
public fun sinh(x: Double): Double

@GoIntrinsic("float32(math.Sinh(float64(\$0)))")
public fun sinh(x: Float): Float

@GoIntrinsic("math.Cosh(\$0)")
public fun cosh(x: Double): Double

@GoIntrinsic("float32(math.Cosh(float64(\$0)))")
public fun cosh(x: Float): Float

@GoIntrinsic("math.Tanh(\$0)")
public fun tanh(x: Double): Double

@GoIntrinsic("float32(math.Tanh(float64(\$0)))")
public fun tanh(x: Float): Float

@GoIntrinsic("math.Asinh(\$0)")
public fun asinh(x: Double): Double

@GoIntrinsic("float32(math.Asinh(float64(\$0)))")
public fun asinh(x: Float): Float

@GoIntrinsic("math.Acosh(\$0)")
public fun acosh(x: Double): Double

@GoIntrinsic("float32(math.Acosh(float64(\$0)))")
public fun acosh(x: Float): Float

@GoIntrinsic("math.Atanh(\$0)")
public fun atanh(x: Double): Double

@GoIntrinsic("float32(math.Atanh(float64(\$0)))")
public fun atanh(x: Float): Float

/** The natural logarithm (Kotlin `ln`). */
@GoIntrinsic("math.Log(\$0)")
public fun ln(x: Double): Double

@GoIntrinsic("float32(math.Log(float64(\$0)))")
public fun ln(x: Float): Float

@GoIntrinsic("math.Log10(\$0)")
public fun log10(x: Double): Double

@GoIntrinsic("float32(math.Log10(float64(\$0)))")
public fun log10(x: Float): Float

@GoIntrinsic("math.Exp(\$0)")
public fun exp(x: Double): Double

@GoIntrinsic("float32(math.Exp(float64(\$0)))")
public fun exp(x: Float): Float

@GoIntrinsic("math.Hypot(\$0, \$1)")
public fun hypot(x: Double, y: Double): Double

@GoIntrinsic("float32(math.Hypot(float64(\$0), float64(\$1)))")
public fun hypot(x: Float, y: Float): Float

/** -1.0, 0.0 or 1.0 by the sign; NaN and the signed zeros are returned unchanged, as in Kotlin. */
public inline fun sign(x: Double): Double = if (x > 0.0) 1.0 else if (x < 0.0) -1.0 else x

/** As the `Double` form, on a `Float`. */
public inline fun sign(x: Float): Float = if (x > 0.0F) 1.0F else if (x < 0.0F) -1.0F else x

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

@GoIntrinsic("min(\$0, \$1)")
public fun min(a: Float, b: Float): Float

@GoIntrinsic("max(\$0, \$1)")
public fun max(a: Float, b: Float): Float
