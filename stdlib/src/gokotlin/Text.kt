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

/** The code points of the string, in order (`for (c in this) c.code`). */
public inline fun String.codePoints(): List<Int> {
    val out = ArrayList<Int>()
    for (c in this) out.add(c.code)
    return out
}
