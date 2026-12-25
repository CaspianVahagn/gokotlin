@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package gokotlin.text

import gokotlin.internal.GoIntrinsic

// P-417: the order of a `String` is Go's, UTF-8 bytes (= Unicode code points); these name the order of Kotlin/JVM (UTF-16 code units) and the code points of a string.

/**
 * `compareTo` in Kotlin/JVM's order (UTF-16 code units): negative, zero or positive. It differs from `compareTo` and `<` of the dialect (code point order) only between a
 * character above U+FFFF and one in U+E000..U+FFFF; the result is -1, 0 or 1.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CompareUTF16(\$0, \$1)")
public fun String.compareToUtf16(other: String): Int

/** The order of [compareToUtf16], for `sortedWith(utf16Comparator)`, `maxWith`, `sortWith`. */
public inline val utf16Comparator: Comparator<String> get() = Comparator { a, b -> a.compareToUtf16(b) }

/** The code point that starts at byte [index] (`this[index].code`, D7: indexes are bytes; a continuation byte or an invalid sequence is U+FFFD). */
public inline fun String.codePointAt(index: Int): Int = this[index].code

/** The number of code points in [startIndex] (inclusive) until [endIndex] (exclusive), both byte indexes. */
@GoIntrinsic("`unicode/utf8`.RuneCountInString(\$0[\$1:\$2])")
public fun String.codePointCount(startIndex: Int, endIndex: Int): Int

/** The number of UTF-16 code units (P-519, ADR-0061): the `length` of the text on the JVM and in JavaScript. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.UTF16Length(\$0)")
public fun String.utf16Length(): Int

/** The UTF-16 offset of the byte [index]: inside a character that of its start, `utf16Length()` for `length`; else an `IndexOutOfBoundsException`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.UTF16OffsetOf(\$0, \$1)")
public fun String.utf16OffsetOf(index: Int): Int

/** The byte index of the UTF-16 [offset] (a position of LSP, JavaScript or the JVM): inside a character its start, `length` for `utf16Length()`; else an `IndexOutOfBoundsException`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.IndexOfUTF16Offset(\$0, \$1)")
public fun String.indexOfUtf16Offset(offset: Int): Int
