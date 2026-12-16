package kotlin

import gokotlin.internal.GoIntrinsic

/**
 * P-352: a `Number` is Go's `any` holding an `int8`, `int16`, `int`, `int64`, `float32` or `float64` (TypeMapper.isNumber): its members are the rt helpers of
 * rt/number.go, which convert by the dynamic type as the member of that class does. The members of `Int`, `Double`, ... override these without an
 * intrinsic, so a call on a value of a static primitive type stays the Go conversion of codegen.Operators.
 */
public abstract class Number {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NumberToByte(\$0)")
    public abstract fun toByte(): Byte

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NumberToShort(\$0)")
    public abstract fun toShort(): Short

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NumberToInt(\$0)")
    public abstract fun toInt(): Int

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NumberToLong(\$0)")
    public abstract fun toLong(): Long

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NumberToFloat(\$0)")
    public abstract fun toFloat(): Float

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NumberToDouble(\$0)")
    public abstract fun toDouble(): Double
}
