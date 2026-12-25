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

/** The number of UTF-16 code units (P-519, ADR-0061): the `length` of the text on the JVM and in JavaScript. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.UTF16Length(\$0)")
public fun String.utf16Length(): Int

/** The UTF-16 offset of the byte [index]: inside a character that of its start, `utf16Length()` for `length`; else an `IndexOutOfBoundsException`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.UTF16OffsetOf(\$0, \$1)")
public fun String.utf16OffsetOf(index: Int): Int

/** The byte index of the UTF-16 [offset] (a position of LSP, JavaScript or the JVM): inside a character its start, `length` for `utf16Length()`; else an `IndexOutOfBoundsException`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.IndexOfUTF16Offset(\$0, \$1)")
public fun String.indexOfUtf16Offset(offset: Int): Int

// P-520 (ADR-0061 section 4): graphemes, what a reader calls a character. Only rt/grapheme holds the Unicode tables, so nothing else may call it.

/**
 * The graphemes of the text in order, what a reader calls characters: a flag, a family emoji, `e` with its accent (the extended grapheme clusters of Unicode's UAX #29). Each
 * one is a part of the text, no copy. A byte that is not valid UTF-8 is one of its own, so the graphemes joined are the text.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/grapheme`.All(\$0)")
public fun String.graphemes(): Sequence<String>

/** The number of [graphemes]. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/grapheme`.Count(\$0)")
public fun String.graphemeCount(): Int

/** The first [n] [graphemes], the whole text when it has no more; an `IllegalArgumentException` for a negative [n]. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/grapheme`.Take(\$0, \$1)")
public fun String.takeGraphemes(n: Int): String

/** The text without its first [n] [graphemes]. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/grapheme`.Drop(\$0, \$1)")
public fun String.dropGraphemes(n: Int): String

/** The last [n] [graphemes]. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/grapheme`.TakeLast(\$0, \$1)")
public fun String.takeLastGraphemes(n: Int): String

/** The text without its last [n] [graphemes]. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/grapheme`.DropLast(\$0, \$1)")
public fun String.dropLastGraphemes(n: Int): String

/**
 * Where a cursor at the byte [index] goes to the left, and where backspace deletes from: the start of the grapheme in front of [index], or of the one that [index] is inside
 * of; 0 for 0. An `IndexOutOfBoundsException` for an [index] outside `0..length`.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/grapheme`.BoundaryBefore(\$0, \$1)")
public fun String.graphemeBoundaryBefore(index: Int): Int

/** Where a cursor at the byte [index] goes to the right: the end of the grapheme that starts at [index] or that [index] is inside of; `length` for `length`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/grapheme`.BoundaryAfter(\$0, \$1)")
public fun String.graphemeBoundaryAfter(index: Int): Int
