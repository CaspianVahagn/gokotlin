@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.text

import gokotlin.internal.GoIntrinsic
import kotlin.collections.panicEmptyCollection

// String API (S2-07, D7): `length`, `s[i]`, `substring` and `indexOf` count bytes; `runeCount`, `runes` and `for (c in s)` count code
// points. Most functions are a `strings` / `unicode` call; the `rt/strutil` package holds the conversions that need a check (`toInt`,
// `padStart`, `bytes`). `uppercase` / `lowercase` are in kotlin/String.kt; `length`, `get`, `isEmpty` are members of String.

@GoIntrinsic("strings.TrimSpace(\$0)")
public fun String.trim(): String

@GoIntrinsic("strings.TrimLeftFunc(\$0, unicode.IsSpace)")
public fun String.trimStart(): String

@GoIntrinsic("strings.TrimRightFunc(\$0, unicode.IsSpace)")
public fun String.trimEnd(): String

@GoIntrinsic("strings.Split(\$0, \$1)")
public fun String.split(delimiter: String): List<String>

/** Go's `\n` split only: a `\r\n` line keeps its `\r` (Kotlin also splits on `\r`, a difference). A trailing newline gives a last empty line, as in Kotlin. */
@GoIntrinsic("strings.Split(\$0, \"\\n\")")
public fun String.lines(): List<String>

@GoIntrinsic("strings.HasPrefix(\$0, \$1)")
public fun String.startsWith(prefix: String): Boolean

@GoIntrinsic("strings.HasSuffix(\$0, \$1)")
public fun String.endsWith(suffix: String): Boolean

@GoIntrinsic("strings.Contains(\$0, \$1)")
public operator fun String.contains(other: String): Boolean

@GoIntrinsic("strings.ContainsRune(\$0, \$1)")
public operator fun String.contains(char: Char): Boolean

/** Replaces every occurrence of [oldValue] (no `ignoreCase`). */
@GoIntrinsic("strings.ReplaceAll(\$0, \$1, \$2)")
public fun String.replace(oldValue: String, newValue: String): String

/** The bytes from [startIndex] (inclusive) to [endIndex] (exclusive); out of range is a Go panic until S4. */
@GoIntrinsic("\$0[\$1:\$2]")
public fun String.substring(startIndex: Int, endIndex: Int): String

@GoIntrinsic("\$0[\$1:]")
public fun String.substring(startIndex: Int): String

/** The byte index of the first occurrence of [string], or -1. */
@GoIntrinsic("strings.Index(\$0, \$1)")
public fun String.indexOf(string: String): Int

/** The byte index of the first occurrence of [char], or -1. */
@GoIntrinsic("strings.IndexRune(\$0, \$1)")
public fun String.indexOf(char: Char): Int

/** [n] copies; a negative [n] is a Go panic (Kotlin: IllegalArgumentException, S4). */
@GoIntrinsic("strings.Repeat(\$0, \$1)")
public fun String.repeat(n: Int): String

@GoIntrinsic("strings.TrimSpace(\$0) == \"\"")
public fun String.isBlank(): Boolean

@GoIntrinsic("strings.TrimSpace(\$0) != \"\"")
public fun String.isNotBlank(): Boolean

@GoIntrinsic("len(\$0) != 0")
public fun String.isNotEmpty(): Boolean

/** The code points as an array (`[]rune`, D5): a `Char` is a rune, so a non-ASCII letter is one element. */
@GoIntrinsic("[]rune(\$0)")
public fun String.toCharArray(): CharArray

/** The code points (`[]rune`). The count is `runeCount()`, and `length` is the byte count (D7). */
@GoIntrinsic("[]rune(\$0)")
public fun String.runes(): List<Char>

@GoIntrinsic("`unicode/utf8`.RuneCountInString(\$0)")
public fun String.runeCount(): Int

/** The UTF-8 bytes as `Byte`s (`int8`). */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt/strutil`.Bytes(\$0)")
public fun String.bytes(): List<Byte>

/** A decimal `Int`; a bad input throws Kotlin's `NumberFormatException` (S4-08). */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt/strutil`.Atoi(\$0)")
public fun String.toInt(): Int

/** The decimal `Int` or `null` (a `*int`, S3-09). */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt/strutil`.AtoiOrNil(\$0)")
public fun String.toIntOrNull(): Int?

@GoIntrinsic("`github.com/gokotlin/gokotlin/rt/strutil`.ParseInt64(\$0)")
public fun String.toLong(): Long

@GoIntrinsic("`github.com/gokotlin/gokotlin/rt/strutil`.ParseFloat(\$0)")
public fun String.toDouble(): Double

/** The number or `null` (a `*float64`, S3-09). */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt/strutil`.ParseFloatOrNil(\$0)")
public fun String.toDoubleOrNull(): Double?

/** The string padded at the start with [padChar] to [length] bytes (D7); the pad is ASCII for an exact length. */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt/strutil`.PadStart(\$0, \$1, \$2)")
public fun String.padStart(length: Int, padChar: Char = ' '): String

@GoIntrinsic("`github.com/gokotlin/gokotlin/rt/strutil`.PadEnd(\$0, \$1, \$2)")
public fun String.padEnd(length: Int, padChar: Char = ' '): String

/** The code points in reverse order (rune-aware, not bytes). */
public inline fun String.reversed(): String {
    var result = ""
    for (c in this) {
        result = "" + c + result
    }
    return result
}

/** The first code point; an empty string fails (Kotlin: NoSuchElementException, S4-02). */
public inline fun String.first(): Char {
    for (c in this) {
        return c
    }
    panicEmptyCollection("Char sequence is empty.")
}

/** The last code point; an empty string fails (Kotlin: NoSuchElementException, S4-02). */
public inline fun String.last(): Char {
    if (isEmpty()) {
        panicEmptyCollection("Char sequence is empty.")
    }
    var result = ' '
    for (c in this) {
        result = c
    }
    return result
}
