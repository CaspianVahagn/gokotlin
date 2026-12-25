@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package gokotlin.internal

// P-504 (ADR-0063): what FormatLowering writes a `format` with, beside string templates. Only basic types reach `fmt.Sprintf`.

@GoIntrinsic("fmt.Sprintf(\$0, \$1)")
public fun formatSprintf(format: String, vararg args: Any?): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.FormatFixed(\$0, \$1)")
public fun formatFixed(x: Double, precision: Int): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.FormatFixed(float64(\$0), \$1)")
public fun formatFixedFloat(x: Float, precision: Int): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.FormatFixedOrNull(\$0, \$1)")
public fun formatFixedOrNull(x: Double?, precision: Int): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.FormatFixedOrNull(\$0, \$1)")
public fun formatFixedFloatOrNull(x: Float?, precision: Int): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.FormatExp(\$0, \$1)")
public fun formatExp(x: Double, precision: Int): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.FormatExp(float64(\$0), \$1)")
public fun formatExpFloat(x: Float, precision: Int): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.FormatExpOrNull(\$0, \$1)")
public fun formatExpOrNull(x: Double?, precision: Int): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.FormatExpOrNull(\$0, \$1)")
public fun formatExpFloatOrNull(x: Float?, precision: Int): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.GroupDigits(\$0)")
public fun formatGroup(s: String): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.PlusSign(\$0)")
public fun formatPlus(s: String): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ZeroPad(\$0, \$1)")
public fun formatZeroPad(s: String, width: Int): String

@GoIntrinsic("strings.ToUpper(\$0)")
public fun formatUpper(s: String): String

/** `%c` of a number: its code point, an `IllegalArgumentException` for a number that is none. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.CharOf(int(\$0))")
public fun formatCodePoint(code: Byte): Char

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.CharOf(int(\$0))")
public fun formatCodePointShort(code: Short): Char

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.CharOf(\$0)")
public fun formatCodePointInt(code: Int): Char

/** The bits of a signed number as `%x` and `%o` write them: a negative one in two's complement of its own width. */
@GoIntrinsic("uint8(\$0)")
public fun formatBits(x: Byte): UByte

@GoIntrinsic("uint16(\$0)")
public fun formatBitsShort(x: Short): UShort

@GoIntrinsic("uint(\$0)")
public fun formatBitsInt(x: Int): UInt

@GoIntrinsic("uint64(\$0)")
public fun formatBitsLong(x: Long): ULong
