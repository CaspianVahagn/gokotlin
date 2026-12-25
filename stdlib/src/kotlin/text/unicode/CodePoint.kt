@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")
@file:OptIn(ExperimentalUnicodeApi::class)

package kotlin.text.unicode

import gokotlin.internal.GoIntrinsic
import gokotlin.internal.seq
import kotlin.sequences.Sequence

// P-518 (ADR-0061 section 2): the names of Kotlin 2.5 whose meaning survives. A `Char` is a whole code point here (a Go rune), so `CodePoint` is
// another name of it; an index is a byte index. Left out on purpose (a compile error): `size`, `isBasic`, `isSupplementary` and the surrogates.

/** Marks the experimental code point API of Kotlin 2.5. */
@RequiresOptIn
@Target(
    AnnotationTarget.CLASS, AnnotationTarget.ANNOTATION_CLASS, AnnotationTarget.PROPERTY, AnnotationTarget.FIELD, AnnotationTarget.LOCAL_VARIABLE, AnnotationTarget.VALUE_PARAMETER,
    AnnotationTarget.CONSTRUCTOR, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER, AnnotationTarget.TYPEALIAS,
)
public annotation class ExperimentalUnicodeApi

/** A code point: a `Char` here. */
@ExperimentalUnicodeApi
public typealias CodePoint = Char

/** `a..b` of two code points. */
@ExperimentalUnicodeApi
public typealias CodePointRange = kotlin.ranges.CharRange

/** The code point [code], 0 .. 0x10FFFF; else an `IllegalArgumentException`. */
@ExperimentalUnicodeApi
public inline fun CodePoint(code: Int): CodePoint = Char(code)

@ExperimentalUnicodeApi
public inline fun Char.toCodePoint(): CodePoint = this

@ExperimentalUnicodeApi
public inline fun Int.toCodePoint(): CodePoint = Char(this)

/** The code point that starts at byte [index]; inside a character or at a broken byte it is U+FFFD. */
@ExperimentalUnicodeApi
public inline fun String.codePointAt(index: Int): CodePoint = this[index]

/** The code point that ends before byte [index]. */
@ExperimentalUnicodeApi
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.CodePointBefore(\$0, \$1)")
public fun String.codePointBefore(index: Int): CodePoint

/** The number of code points from byte [startIndex] to byte [endIndex]. */
@ExperimentalUnicodeApi
@GoIntrinsic("`unicode/utf8`.RuneCountInString(\$0)")
public fun String.codePointCount(): Int

@ExperimentalUnicodeApi
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.CodePointCount(\$0, \$1, len(\$0))")
public fun String.codePointCount(startIndex: Int): Int

@ExperimentalUnicodeApi
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.CodePointCount(\$0, \$1, \$2)")
public fun String.codePointCount(startIndex: Int, endIndex: Int): Int

/** The byte index that is [codePointOffset] code points after [index], before it for a negative one. */
@ExperimentalUnicodeApi
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.OffsetByCodePoints(\$0, \$1, \$2)")
public fun String.offsetByCodePoints(index: Int, codePointOffset: Int): Int

@ExperimentalUnicodeApi
public inline fun String.asCodePointSequence(): Sequence<CodePoint> = seq { `yield` ->
    for (c in this) {
        if (!`yield`(c)) {
            return@seq
        }
    }
}

@ExperimentalUnicodeApi
public inline fun String.forEachCodePoint(action: (CodePoint) -> Unit) {
    for (c in this) action(c)
}

@ExperimentalUnicodeApi
public inline fun CodePoint.lowercaseCodePoint(): CodePoint = lowercaseChar()

@ExperimentalUnicodeApi
public inline fun CodePoint.uppercaseCodePoint(): CodePoint = uppercaseChar()

@ExperimentalUnicodeApi
public inline fun StringBuilder.appendCodePoint(value: CodePoint): StringBuilder = append(value)

@ExperimentalUnicodeApi
public inline fun StringBuilder.insertCodePointAt(index: Int, value: CodePoint): StringBuilder = insert(index, value)

/** The character that starts at byte [index] replaced by [value]; an index inside a character throws `IllegalArgumentException`. */
@ExperimentalUnicodeApi
public inline fun StringBuilder.setCodePointAt(index: Int, value: CodePoint): StringBuilder {
    set(index, value)
    return this
}

/** Removes the whole character that holds byte [index]. */
@ExperimentalUnicodeApi
public inline fun StringBuilder.deleteCodePointAt(index: Int): StringBuilder = deleteCharAt(index)
