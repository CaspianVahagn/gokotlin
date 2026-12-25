@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.text

import gokotlin.internal.GoIntrinsic
import gokotlin.internal.compareIgnoreCase
import gokotlin.internal.containsIgnoreCase
import gokotlin.internal.equalIgnoreCase
import gokotlin.internal.hasPrefixIgnoreCase
import gokotlin.internal.hasSuffixIgnoreCase
import gokotlin.internal.indexIgnoreCase
import gokotlin.internal.lastIndexIgnoreCase
import gokotlin.internal.replaceFirstIgnoreCase
import gokotlin.internal.replaceIgnoreCase
import kotlin.contracts.contract
import kotlin.sequences.Sequence
import kotlin.sequences.asSequence

// The text functions of P-500: indexes and ranges count bytes (ADR-0020, ADR-0061). `ignoreCase` compares one code point with one, as Kotlin/JVM
// compares Chars; where it has no default, the form without it is another declaration (a single Go call).

public inline fun String.startsWith(prefix: String, ignoreCase: Boolean): Boolean = if (ignoreCase) hasPrefixIgnoreCase(this, prefix) else startsWith(prefix)

public inline fun String.startsWith(char: Char, ignoreCase: Boolean): Boolean = if (ignoreCase) hasPrefixIgnoreCase(this, char.toString()) else startsWith(char)

public inline fun String.endsWith(suffix: String, ignoreCase: Boolean): Boolean = if (ignoreCase) hasSuffixIgnoreCase(this, suffix) else endsWith(suffix)

public inline fun String.endsWith(char: Char, ignoreCase: Boolean): Boolean = if (ignoreCase) hasSuffixIgnoreCase(this, char.toString()) else endsWith(char)

public inline fun String.contains(other: String, ignoreCase: Boolean): Boolean = if (ignoreCase) containsIgnoreCase(this, other) else contains(other)

public inline fun String.contains(char: Char, ignoreCase: Boolean): Boolean = if (ignoreCase) containsIgnoreCase(this, char.toString()) else contains(char)

public inline fun String.indexOf(string: String, startIndex: Int = 0, ignoreCase: Boolean): Int = if (ignoreCase) indexIgnoreCase(this, string, startIndex) else indexOf(string, startIndex)

public inline fun String.lastIndexOf(string: String, ignoreCase: Boolean): Int = if (ignoreCase) lastIndexIgnoreCase(this, string) else lastIndexOf(string)

public inline fun String.indexOf(char: Char, startIndex: Int = 0, ignoreCase: Boolean): Int = if (ignoreCase) indexIgnoreCase(this, char.toString(), startIndex) else indexOf(char, startIndex)

public inline fun String.lastIndexOf(char: Char, ignoreCase: Boolean): Int = if (ignoreCase) lastIndexIgnoreCase(this, char.toString()) else lastIndexOf(char)

public inline fun String.replace(oldValue: String, newValue: String, ignoreCase: Boolean): String = if (ignoreCase) replaceIgnoreCase(this, oldValue, newValue) else replace(oldValue, newValue)

/** The first occurrence of [oldValue] replaced. */
@GoIntrinsic("strings.Replace(\$0, \$1, \$2, 1)")
public fun String.replaceFirst(oldValue: String, newValue: String): String

@GoIntrinsic("strings.Replace(\$0, string(\$1), string(\$2), 1)")
public fun String.replaceFirst(oldChar: Char, newChar: Char): String

public inline fun String.replaceFirst(oldValue: String, newValue: String, ignoreCase: Boolean): String = if (ignoreCase) replaceFirstIgnoreCase(this, oldValue, newValue) else replaceFirst(oldValue, newValue)

public inline fun String.replaceFirst(oldChar: Char, newChar: Char, ignoreCase: Boolean): String = if (ignoreCase) replaceFirstIgnoreCase(this, oldChar.toString(), newChar.toString()) else replaceFirst(oldChar, newChar)

public inline fun String?.equals(other: String?, ignoreCase: Boolean): Boolean = if (this == null || other == null) this == other else if (ignoreCase) equalIgnoreCase(this, other) else this == other

public inline fun String.equals(other: String, ignoreCase: Boolean): Boolean = if (ignoreCase) equalIgnoreCase(this, other) else this == other

public inline fun String.compareTo(other: String, ignoreCase: Boolean): Int = if (ignoreCase) compareIgnoreCase(this, other) else this.compareTo(other)

@GoIntrinsic("\$0 == \$1")
public fun String.contentEquals(other: String): Boolean

public inline fun String.contentEquals(other: String, ignoreCase: Boolean): Boolean = if (ignoreCase) equalIgnoreCase(this, other) else this == other

/** The longest common start, whole characters. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.CommonPrefix(\$0, \$1, \$2)")
public fun String.commonPrefixWith(other: String, ignoreCase: Boolean = false): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.CommonSuffix(\$0, \$1, \$2)")
public fun String.commonSuffixWith(other: String, ignoreCase: Boolean = false): String

/** Offsets and [length] count bytes. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.RegionMatches(\$0, \$1, \$2, \$3, \$4, \$5)")
public fun String.regionMatches(thisOffset: Int, other: String, otherOffset: Int, length: Int, ignoreCase: Boolean = false): Boolean

/** At most [limit] pieces, 0 for all; a negative [limit] throws `IllegalArgumentException`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.SplitLimit(\$0, \$1, \$2)")
public fun String.split(delimiter: String, limit: Int): List<String>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.SplitLimit(\$0, string(\$1), \$2)")
public fun String.split(delimiter: Char, limit: Int): List<String>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.SplitWith(\$0, []string{\$1}, false, \$2)")
public fun String.split(vararg delimiters: String, limit: Int): List<String>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.SplitWith(\$0, []string{\$1}, \$2, 0)")
public fun String.split(vararg delimiters: String, ignoreCase: Boolean): List<String>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.SplitWith(\$0, []string{\$1}, \$2, \$3)")
public fun String.split(vararg delimiters: String, ignoreCase: Boolean, limit: Int): List<String>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.SplitWith(\$0, `github.com/CaspianVahagn/gokotlin/rt/strutil`.Strings([]rune{\$1}), false, \$2)")
public fun String.split(vararg delimiters: Char, limit: Int): List<String>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.SplitWith(\$0, `github.com/CaspianVahagn/gokotlin/rt/strutil`.Strings([]rune{\$1}), \$2, 0)")
public fun String.split(vararg delimiters: Char, ignoreCase: Boolean): List<String>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.SplitWith(\$0, `github.com/CaspianVahagn/gokotlin/rt/strutil`.Strings([]rune{\$1}), \$2, \$3)")
public fun String.split(vararg delimiters: Char, ignoreCase: Boolean, limit: Int): List<String>

/** The [lines] as a `Sequence`. */
public inline fun String.lineSequence(): Sequence<String> = lines().asSequence()

/** The first byte index from [startIndex] on at which one of [chars] starts, or -1. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.IndexOfAny(\$0, `github.com/CaspianVahagn/gokotlin/rt/strutil`.Strings(\$1), \$2, \$3)")
public fun String.indexOfAny(chars: CharArray, startIndex: Int = 0, ignoreCase: Boolean = false): Int

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.IndexOfAny(\$0, \$1, \$2, \$3)")
public fun String.indexOfAny(strings: List<String>, startIndex: Int = 0, ignoreCase: Boolean = false): Int

/** Without the bytes from [startIndex] until [endIndex]. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.RemoveRange(\$0, \$1, \$2)")
public fun String.removeRange(startIndex: Int, endIndex: Int): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ReplaceRange(\$0, \$1, \$2, \$3)")
public fun String.replaceRange(startIndex: Int, endIndex: Int, replacement: String): String

// the range forms read the two bounds of the range written at the call (a range is no value, P-123; `IrToGo.textOfRange`)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Substring(\$0, \$1)")
public fun String.substring(range: kotlin.ranges.IntRange): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.SliceRange(\$0, \$1)")
public fun String.slice(indices: kotlin.ranges.IntRange): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.RemoveRange(\$0, \$1)")
public fun String.removeRange(range: kotlin.ranges.IntRange): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ReplaceRange(\$0, \$1, \$2)")
public fun String.replaceRange(range: kotlin.ranges.IntRange, replacement: String): String

/** The characters that start at the byte indexes. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.SliceIndices(\$0, \$1)")
public fun String.slice(indices: List<Int>): String

@GoIntrinsic("\$0[\$1:\$2]")
public fun String.subSequence(startIndex: Int, endIndex: Int): String

/** `length - 1`, a byte index (D7). */
public inline val String.lastIndex: Int get() = length - 1

/** [replacement] in place of the part before the first [delimiter]; [missingDelimiterValue] (the string) when there is none. */
public inline fun String.replaceBefore(delimiter: String, replacement: String, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.indexOf(delimiter)
    return if (index < 0) missingDelimiterValue else replacement + text.substring(index)
}

/** [replacement] in place of the part before the first [delimiter]; [missingDelimiterValue] (the string) when there is none. */
public inline fun String.replaceBefore(delimiter: Char, replacement: String, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.indexOf(delimiter)
    return if (index < 0) missingDelimiterValue else replacement + text.substring(index)
}

/** [replacement] in place of the part after the first [delimiter]; [missingDelimiterValue] (the string) when there is none. */
public inline fun String.replaceAfter(delimiter: String, replacement: String, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.indexOf(delimiter)
    return if (index < 0) missingDelimiterValue else text.substring(0, index + delimiter.length) + replacement
}

/** [replacement] in place of the part after the first [delimiter]; [missingDelimiterValue] (the string) when there is none. */
public inline fun String.replaceAfter(delimiter: Char, replacement: String, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.indexOf(delimiter)
    return if (index < 0) missingDelimiterValue else text.substring(0, index + 1) + replacement
}

/** [replacement] in place of the part before the last [delimiter]; [missingDelimiterValue] (the string) when there is none. */
public inline fun String.replaceBeforeLast(delimiter: String, replacement: String, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.lastIndexOf(delimiter)
    return if (index < 0) missingDelimiterValue else replacement + text.substring(index)
}

/** [replacement] in place of the part before the last [delimiter]; [missingDelimiterValue] (the string) when there is none. */
public inline fun String.replaceBeforeLast(delimiter: Char, replacement: String, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.lastIndexOf(delimiter)
    return if (index < 0) missingDelimiterValue else replacement + text.substring(index)
}

/** [replacement] in place of the part after the last [delimiter]; [missingDelimiterValue] (the string) when there is none. */
public inline fun String.replaceAfterLast(delimiter: String, replacement: String, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.lastIndexOf(delimiter)
    return if (index < 0) missingDelimiterValue else text.substring(0, index + delimiter.length) + replacement
}

/** [replacement] in place of the part after the last [delimiter]; [missingDelimiterValue] (the string) when there is none. */
public inline fun String.replaceAfterLast(delimiter: Char, replacement: String, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.lastIndexOf(delimiter)
    return if (index < 0) missingDelimiterValue else text.substring(0, index + 1) + replacement
}

/** The string without [prefix] and [suffix] when it has both, not overlapping; else the string itself. */
public inline fun String.removeSurrounding(prefix: String, suffix: String): String {
    val text = this
    return if (text.length >= prefix.length + suffix.length && text.startsWith(prefix) && text.endsWith(suffix)) text.substring(prefix.length, text.length - suffix.length) else text
}

/** As [removeSurrounding] with [delimiter] at both ends. */
public inline fun String.removeSurrounding(delimiter: String): String = removeSurrounding(delimiter, delimiter)

/** True for null and the empty string. */
public inline fun String?.isNullOrEmpty(): Boolean {
    contract { returns(false) implies (this@isNullOrEmpty != null) }
    return this == null || this.length == 0
}

/** True for null and a blank string. */
public inline fun String?.isNullOrBlank(): Boolean {
    contract { returns(false) implies (this@isNullOrBlank != null) }
    return this == null || this.isBlank()
}

/** True for "true" in any case. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.EqualIgnoreCase(\$0, \"true\")")
public fun String.toBoolean(): Boolean

public inline fun String?.toBoolean(): Boolean = this != null && equalIgnoreCase(this, "true")

/** "true" or "false", else an `IllegalArgumentException`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseBoolStrict(\$0)")
public fun String.toBooleanStrict(): Boolean

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseBoolStrictOrNil(\$0)")
public fun String.toBooleanStrictOrNull(): Boolean?

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseInt8(\$0, 10)")
public fun String.toByte(): Byte

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseInt8(\$0, \$1)")
public fun String.toByte(radix: Int): Byte

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseInt8OrNil(\$0, 10)")
public fun String.toByteOrNull(): Byte?

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseInt8OrNil(\$0, \$1)")
public fun String.toByteOrNull(radix: Int): Byte?

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseInt16(\$0, 10)")
public fun String.toShort(): Short

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseInt16(\$0, \$1)")
public fun String.toShort(radix: Int): Short

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseInt16OrNil(\$0, 10)")
public fun String.toShortOrNull(): Short?

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseInt16OrNil(\$0, \$1)")
public fun String.toShortOrNull(radix: Int): Short?

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseUint8(\$0)")
public fun String.toUByte(): UByte

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseUint8OrNil(\$0)")
public fun String.toUByteOrNull(): UByte?

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseUint16(\$0)")
public fun String.toUShort(): UShort

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseUint16OrNil(\$0)")
public fun String.toUShortOrNull(): UShort?

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseUint(\$0)")
public fun String.toUInt(): UInt

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseUintOrNil(\$0)")
public fun String.toUIntOrNull(): UInt?
