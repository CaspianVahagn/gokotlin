@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.text

import gokotlin.internal.GoIntrinsic
import gokotlin.internal.lastChar
import gokotlin.internal.runeWidth
import kotlin.collections.panicEmptyCollection

// String API (S2-07, D7, ADR-0061): `length`, `s[i]`, `substring` and `indexOf` count bytes; a number of characters (`take`, `drop`,
// `chunked`, `count`, `padStart`), `runes` and `for (c in s)` count code points. Most functions are a `strings` / `unicode` call; the `rt/strutil` package holds the conversions that need a check (`toInt`,
// `padStart`, `bytes`). `uppercase` / `lowercase` are in kotlin/String.kt; `length`, `get`, `isEmpty` are members of String.

/** `kotlin.text.String(bytes)`: the string that the UTF-8 bytes spell (a copy), as `ByteArray.decodeToString()`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.DecodeToString(\$0)")
public fun String(bytes: ByteArray): String

/** Trims Kotlin's `isWhitespace` set (Q81, `rt/strutil.IsWhitespace`), not Go's `unicode.IsSpace`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Trim(\$0)")
public fun String.trim(): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.TrimStart(\$0)")
public fun String.trimStart(): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.TrimEnd(\$0)")
public fun String.trimEnd(): String

@GoIntrinsic("strings.Split(\$0, \$1)")
public fun String.split(delimiter: String): List<String>

/**
 * Splits at every occurrence of one of [delimiters] (P-114, Q468): at each position the first delimiter of the list that matches there ends the piece, matches do not overlap, no
 * match is the string itself. An empty delimiter is ignored (Kotlin splits between every character for it).
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.SplitAny(\$0, []string{\$1})")
public fun String.split(vararg delimiters: String): List<String>

/** As the `String` form, the delimiters are characters. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.SplitAnyRunes(\$0, []rune{\$1})")
public fun String.split(vararg delimiters: Char): List<String>

/** Without the trailing code points that are one of [chars] (P-114, Q468); no chars trim nothing. */
@GoIntrinsic("strings.TrimRight(\$0, string([]rune{\$1}))")
public fun String.trimEnd(vararg chars: Char): String

/** Without the leading code points that are one of [chars] (P-114). */
@GoIntrinsic("strings.TrimLeft(\$0, string([]rune{\$1}))")
public fun String.trimStart(vararg chars: Char): String

/** The byte index of the first occurrence of [string] at or after [startIndex] (a negative one counts as 0), or -1 (P-114, Q468). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.IndexFrom(\$0, \$1, \$2)")
public fun String.indexOf(string: String, startIndex: Int): Int

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.IndexFrom(\$0, string(\$1), \$2)")
public fun String.indexOf(char: Char, startIndex: Int): Int

/** The byte index of the last occurrence of [char] that starts at or before [startIndex], or -1 (EV-017, as `indexOf(char, startIndex)`). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.LastIndexFrom(\$0, string(\$1), \$2)")
public fun String.lastIndexOf(char: Char, startIndex: Int): Int

/** The `Int` of the digits in base [radix] (2..36, else an `IllegalArgumentException`), a leading `-` or `+` allowed, or `null` (P-114, Q468). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ToIntOrNilRadix(\$0, \$1)")
public fun String.toIntOrNull(radix: Int): Int?

/** The digits of the number in base [radix] (2..36, else an `IllegalArgumentException`), lower case, `-` for a negative number (P-114, Q468). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.FormatRadix(int64(\$0), \$1)")
public fun Int.toString(radix: Int): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.FormatRadix(\$0, \$1)")
public fun Long.toString(radix: Int): String

/** Splits on `\r\n`, `\n` and `\r` as Kotlin does (Q81); a trailing line break gives a last empty line. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Lines(\$0)")
public fun String.lines(): List<String>

/**
 * Kotlin's `trimIndent` (P-301): drops a blank first and last line, removes the smallest indent of the non-blank lines from every line. A receiver that is a string constant
 * (a raw literal without templates) folds to the Go string constant at compile time; otherwise `strutil.TrimIndent` runs.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.TrimIndent(\$0)")
public fun String.trimIndent(): String

/** As `trimIndent`, but the removed indent is replaced by [newIndent]. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ReplaceIndent(\$0, \$1)")
public fun String.replaceIndent(newIndent: String = ""): String

/**
 * Drops a blank first and last line and, from every other line, the leading whitespace and the [marginPrefix] (a line without the prefix is kept as it is). A blank
 * [marginPrefix] throws an `IllegalArgumentException`. A constant receiver and prefix fold at compile time (P-301).
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.TrimMargin(\$0, \$1)")
public fun String.trimMargin(marginPrefix: String = "|"): String

/** [indent] before every non-blank line; a blank line shorter than [indent] becomes [indent]. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.PrependIndent(\$0, \$1)")
public fun String.prependIndent(indent: String = "    "): String

@GoIntrinsic("strings.HasPrefix(\$0, \$1)")
public fun String.startsWith(prefix: String): Boolean

/**
 * True when [prefix] starts at the byte index [startIndex] (P-257, ADR-0020). As in Kotlin a negative [startIndex] or one past the end is `false`, also for an empty
 * [prefix]; the end itself starts only the empty prefix. No `ignoreCase`. An rt call, not inline: the inline form needs a copy of the receiver per call (Go rejects a
 * constant slice bound out of range even behind the `&&` that guards it).
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.HasPrefixFrom(\$0, \$1, \$2)")
public fun String.startsWith(prefix: String, startIndex: Int): Boolean

@GoIntrinsic("strings.HasSuffix(\$0, \$1)")
public fun String.endsWith(suffix: String): Boolean

@GoIntrinsic("strings.Contains(\$0, \$1)")
public operator fun String.contains(other: String): Boolean

@GoIntrinsic("strings.ContainsRune(\$0, \$1)")
public operator fun String.contains(char: Char): Boolean

/** As [replace] for a `Char` (Q610): every [oldChar] becomes [newChar]; with [ignoreCase] its upper and lower case match too. */
public inline fun String.replace(oldChar: Char, newChar: Char, ignoreCase: Boolean = false): String {
    if (!ignoreCase) return replace(oldChar.toString(), newChar.toString())
    val result = StringBuilder()
    for (c in this) {
        val same = c == oldChar || c.uppercaseChar() == oldChar.uppercaseChar() || c.lowercaseChar() == oldChar.lowercaseChar()
        result.append(if (same) newChar else c)
    }
    return result.toString()
}

/** Replaces every occurrence of [oldValue] (no `ignoreCase`). */
@GoIntrinsic("strings.ReplaceAll(\$0, \$1, \$2)")
public fun String.replace(oldValue: String, newValue: String): String

/** The first char replaced by [transform] (Q610); the empty string is unchanged. */
// the rest starts after the bytes of the first code point (`substring` is by bytes): of an invalid byte that is 1, not the 3 of its `Char` U+FFFD (P-495)
public inline fun String.replaceFirstChar(transform: (Char) -> Char): String =
    if (isEmpty()) this else transform(this[0]).toString() + substring(runeWidth(this, 0))

/** As the `Char` overload, for a transform that returns the replacement as a `CharSequence` (a `String`, Q610). */
@OverloadResolutionByLambdaReturnType
public inline fun String.replaceFirstChar(transform: (Char) -> CharSequence): String =
    if (isEmpty()) this else transform(this[0]).toString() + substring(runeWidth(this, 0))

/** The chars of the string, in order (Q610, Kotlin's `CharSequence.toList()`). */
public inline fun String.toList(): List<Char> = toCharArray().toList()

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

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.IsBlank(\$0)")
public fun String.isBlank(): Boolean

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.IsNotBlank(\$0)")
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

/** The code points (`[]rune`), for an algorithm by position: `cps[i]` is the i-th character, in constant time (P-517, ADR-0061). The same content as [toList] and [runes]. */
@GoIntrinsic("[]rune(\$0)")
public fun String.toCodePoints(): List<Char>

/** The text of the characters, the way back of [toCodePoints] (`string(cps)`). */
@GoIntrinsic("string(\$0)")
public fun List<Char>.concatToString(): String

/** The text of the characters of the array. */
@GoIntrinsic("string(\$0)")
public fun CharArray.concatToString(): String

/** The text of the characters from [startIndex] until [endIndex]. */
@GoIntrinsic("string(\$0[\$1:\$2])")
public fun CharArray.concatToString(startIndex: Int, endIndex: Int): String

/** `kotlin.text.String(chars)`: the text of the characters. */
@GoIntrinsic("string(\$0)")
public fun String(chars: CharArray): String

/** The UTF-8 bytes as `Byte`s (`int8`). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Bytes(\$0)")
public fun String.bytes(): List<Byte>

/** A decimal `Int`; a bad input throws Kotlin's `NumberFormatException` (S4-08). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Atoi(\$0)")
public fun String.toInt(): Int

/**
 * The `Int` of the digits in base [radix] (2..36, else an `IllegalArgumentException`), a leading `-` or `+` allowed; anything else throws Kotlin's `NumberFormatException`
 * (P-181). A string literal with a literal radix 2, 8, 10 or 16 folds to the Go constant in that base: `FileMode("600".toInt(8))` is `fs.FileMode(0o600)` (ADR-0049).
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.AtoiRadix(\$0, \$1)")
public fun String.toInt(radix: Int): Int

/** The decimal `Int` or `null` (a `*int`, S3-09). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.AtoiOrNil(\$0)")
public fun String.toIntOrNull(): Int?

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseInt64(\$0)")
public fun String.toLong(): Long

/** The decimal `Long`, a leading `-` or `+` allowed, or `null` (a `*int64`): also `null` beyond the `Long` range (P-231, GK-056). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseInt64OrNil(\$0)")
public fun String.toLongOrNull(): Long?

/** The `Long` of the digits in base [radix] (2..36, else an `IllegalArgumentException`), a leading `-` or `+` allowed, or `null` (P-231). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseInt64OrNilRadix(\$0, \$1)")
public fun String.toLongOrNull(radix: Int): Long?

/**
 * The decimal `ULong` (P-258): ASCII digits, a leading `+` allowed (not on its own), at most 2^64 - 1; anything else (`-`, `_`, a digit of another script) throws
 * Kotlin's `NumberFormatException` ("Invalid number format: '...'").
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseUint64(\$0)")
public fun String.toULong(): ULong

/** As [toULong], `null` (a `*uint64`) instead of the exception, also beyond 2^64 - 1 (P-258). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseUint64OrNil(\$0)")
public fun String.toULongOrNull(): ULong?

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseFloat(\$0)")
public fun String.toDouble(): Double

/** The number or `null` (a `*float64`, S3-09). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseFloatOrNil(\$0)")
public fun String.toDoubleOrNull(): Double?

/** A `Float` of the text (EV-019): as `toDouble`, the value is rounded to the `Float` range (Infinity beyond it), bad input throws `NumberFormatException`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseFloat32(\$0)")
public fun String.toFloat(): Float

/** The `Float` or `null` (a `*float32`, EV-019), as `toDoubleOrNull`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ParseFloat32OrNil(\$0)")
public fun String.toFloatOrNull(): Float?

/** The string padded at the start with [padChar] to [length] code points (not bytes like `length`, Q81). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.PadStart(\$0, \$1, \$2)")
public fun String.padStart(length: Int, padChar: Char = ' '): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.PadEnd(\$0, \$1, \$2)")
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
    return lastChar(this)
}

// ------------------------------------------------------------ P-62: functions that ordinary programs use

/** [prefix] removed from the start, or the string itself when it does not start with it. */
public inline fun String.removePrefix(prefix: String): String {
    val text = this // a variable: Go rejects a constant slice bound that is out of range, even in a branch that never runs
    return if (text.startsWith(prefix)) text.substring(prefix.length) else text
}

/** [suffix] removed from the end, or the string itself when it does not end with it. */
public inline fun String.removeSuffix(suffix: String): String {
    val text = this
    return if (text.endsWith(suffix)) text.substring(0, text.length - suffix.length) else text
}

/** The part before the first [delimiter]; [missingDelimiterValue] (the string) when there is none. */
public inline fun String.substringBefore(delimiter: String, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.indexOf(delimiter)
    return if (index < 0) missingDelimiterValue else text.substring(0, index)
}

public inline fun String.substringBefore(delimiter: Char, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.indexOf(delimiter)
    return if (index < 0) missingDelimiterValue else text.substring(0, index)
}

/** The part after the first [delimiter]; [missingDelimiterValue] (the string) when there is none. */
public inline fun String.substringAfter(delimiter: String, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.indexOf(delimiter)
    return if (index < 0) missingDelimiterValue else text.substring(index + delimiter.length)
}

public inline fun String.substringAfter(delimiter: Char, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.indexOf(delimiter)
    return if (index < 0) missingDelimiterValue else text.substring(index + 1)
}

/** The part before the last [delimiter]; [missingDelimiterValue] (the string) when there is none. */
public inline fun String.substringBeforeLast(delimiter: String, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.lastIndexOf(delimiter)
    return if (index < 0) missingDelimiterValue else text.substring(0, index)
}

public inline fun String.substringBeforeLast(delimiter: Char, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.lastIndexOf(delimiter)
    return if (index < 0) missingDelimiterValue else text.substring(0, index)
}

/** The part after the last [delimiter]; [missingDelimiterValue] (the string) when there is none. */
public inline fun String.substringAfterLast(delimiter: String, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.lastIndexOf(delimiter)
    return if (index < 0) missingDelimiterValue else text.substring(index + delimiter.length)
}

public inline fun String.substringAfterLast(delimiter: Char, missingDelimiterValue: String = this): String {
    val text = this
    val index = text.lastIndexOf(delimiter)
    return if (index < 0) missingDelimiterValue else text.substring(index + 1)
}

/** The byte index of the last occurrence of [string], or -1; of an empty [string] the start of the last code point, as Kotlin's `lastIndex` (-1 in an empty string, P-495). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.LastIndex(\$0, \$1)")
public fun String.lastIndexOf(string: String): Int

/** The byte index of the last [string] that starts at or before [startIndex], or -1; a negative [startIndex] finds nothing (P-495). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.LastIndexFrom(\$0, \$1, \$2)")
public fun String.lastIndexOf(string: String, startIndex: Int): Int

/** The byte index of the last occurrence of [char], or -1. */
@GoIntrinsic("strings.LastIndex(\$0, string(\$1))")
public fun String.lastIndexOf(char: Char): Int

/**
 * The first [n] characters (code points, ADR-0061; not bytes as `length` counts them: for a byte position use [substring]). No character is cut; a byte that is not valid
 * UTF-8 counts as one. A negative [n] throws `IllegalArgumentException` (P-484), as in Kotlin; so for [drop], [dropLast] and [takeLast].
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Take(\$0, \$1)")
public fun String.take(n: Int): String

/** Without the first [n] characters (code points). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Drop(\$0, \$1)")
public fun String.drop(n: Int): String

/** Without the last [n] characters (code points). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.DropLast(\$0, \$1)")
public fun String.dropLast(n: Int): String

/** The last [n] characters (code points). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.TakeLast(\$0, \$1)")
public fun String.takeLast(n: Int): String

/** The number of characters (code points, P-516): `length` for ASCII only. */
@GoIntrinsic("`unicode/utf8`.RuneCountInString(\$0)")
public fun String.count(): Int

/** The pieces of [size] characters (code points), the last one may be shorter; parts of this string. A [size] below 1 throws `IllegalArgumentException`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Chunked(\$0, \$1)")
public fun String.chunked(size: Int): List<String>

/** [transform] of each piece of [chunked] (a `String` here, Kotlin's is a `CharSequence`). */
public inline fun <R> String.chunked(size: Int, transform: (String) -> R): List<R> = chunked(size).map(transform)

/** The pieces of [size] characters that start every [step] characters; with [partialWindows] also the shorter ones at the end. [size] and [step] count code points. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Windowed(\$0, \$1, \$2, \$3)")
public fun String.windowed(size: Int, step: Int = 1, partialWindows: Boolean = false): List<String>

/** [transform] of each window of [windowed]. */
public inline fun <R> String.windowed(size: Int, step: Int = 1, partialWindows: Boolean = false, transform: (String) -> R): List<R> =
    windowed(size, step, partialWindows).map(transform)

/** The string, or the result of [defaultValue] when it is empty; `R` is a supertype of the receiver, so `s.ifEmpty { null }` is `String?` (Q400, P-79). */
@Suppress("BOUNDS_NOT_ALLOWED_IF_BOUNDED_BY_TYPE_PARAMETER", "CONFLICTING_UPPER_BOUNDS")
public inline fun <C, R> C.ifEmpty(defaultValue: () -> R): R where C : String, C : R = if (isEmpty()) defaultValue() else this

/** The string, or the result of [defaultValue] when it is blank; `R` is a supertype of the receiver (P-79). */
@Suppress("BOUNDS_NOT_ALLOWED_IF_BOUNDED_BY_TYPE_PARAMETER", "CONFLICTING_UPPER_BOUNDS")
public inline fun <C, R> C.ifBlank(defaultValue: () -> R): R where C : String, C : R = if (isBlank()) defaultValue() else this

/** True when [predicate] holds for some code point. */
public inline fun String.any(predicate: (Char) -> Boolean): Boolean {
    for (c in this) {
        if (predicate(c)) {
            return true
        }
    }
    return false
}

/** True when [predicate] holds for no code point. */
public inline fun String.none(predicate: (Char) -> Boolean): Boolean {
    var holds = true
    for (c in this) {
        if (predicate(c)) {
            holds = false
            break
        }
    }
    return holds
}

/** True when the string is empty. */
public inline fun String.none(): Boolean = isEmpty()

/** The string, or "" for null. */
public inline fun String?.orEmpty(): String = this ?: ""

/** True when [predicate] holds for every code point. */
public inline fun String.all(predicate: (Char) -> Boolean): Boolean {
    for (c in this) {
        if (!predicate(c)) {
            return false
        }
    }
    return true
}

/** The number of code points for which [predicate] holds. */
public inline fun String.count(predicate: (Char) -> Boolean): Int {
    var n = 0
    for (c in this) {
        if (predicate(c)) {
            n++
        }
    }
    return n
}

/** Without the leading and trailing code points that are one of [chars] (`strings.Trim`); no chars trim nothing. */
@GoIntrinsic("strings.Trim(\$0, string([]rune{\$1}))")
public fun String.trim(vararg chars: Char): String

/** Without the leading and trailing code points for which [predicate] holds (EV-017). */
public inline fun String.trim(predicate: (Char) -> Boolean): String = trimStart(predicate).trimEnd(predicate)

/** Without the leading code points for which [predicate] holds (EV-017). The bytes are sliced, so the rest starts at a code point boundary. */
public inline fun String.trimStart(predicate: (Char) -> Boolean): String {
    val text = this
    var start = 0
    for (c in text) {
        if (!predicate(c)) {
            return text.substring(start)
        }
        start += runeWidth(text, start)
    }
    return ""
}

/** Without the trailing code points for which [predicate] holds (EV-017): the end is the byte after the last code point that is kept. */
public inline fun String.trimEnd(predicate: (Char) -> Boolean): String {
    val text = this
    var end = 0
    var pos = 0
    for (c in text) {
        pos += runeWidth(text, pos)
        if (!predicate(c)) {
            end = pos
        }
    }
    return text.substring(0, end)
}

/** The valid indices of the string: `0 until length`, in bytes (D7), as `s[i]` and `substring` index it (EV-017). */
public inline val String.indices: kotlin.ranges.IntRange get() = 0..length - 1

@GoIntrinsic("strings.HasPrefix(\$0, string(\$1))")
public fun String.startsWith(char: Char): Boolean

@GoIntrinsic("strings.HasSuffix(\$0, string(\$1))")
public fun String.endsWith(char: Char): Boolean

@GoIntrinsic("unicode.IsLetter(\$0)")
public fun Char.isLetter(): Boolean

@GoIntrinsic("unicode.IsDigit(\$0)")
public fun Char.isDigit(): Boolean

public inline fun Char.isLetterOrDigit(): Boolean = isLetter() || isDigit()

/** Kotlin's `isWhitespace` set (`strutil.IsWhitespace`), not Go's `unicode.IsSpace`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.IsWhitespace(\$0)")
public fun Char.isWhitespace(): Boolean

/** The upper case of the char (Go's `unicode.ToUpper`, one rune); the basis of `ignoreCase` in [replace]. */
@GoIntrinsic("unicode.ToUpper(\$0)")
public fun Char.uppercaseChar(): Char

/** The lower case of the char (Go's `unicode.ToLower`, one rune). */
@GoIntrinsic("unicode.ToLower(\$0)")
public fun Char.lowercaseChar(): Char

/**
 * Kotlin's `Char.uppercase()` (Q1046): a `String`, with the full mapping of `'ß'` (`"SS"`). The other special casings of SpecialCasing.txt (ligatures, `'ŉ'`) are not
 * in the library yet; `String.uppercase()` has the same gap.
 */
public inline fun Char.uppercase(): String = if (this == 'ß') "SS" else uppercaseChar().toString()

/** Kotlin's `Char.lowercase()` (Q1046): a `String`, `'İ'` is `"i\u0307"` (i and a combining dot) as in Kotlin. */
public inline fun Char.lowercase(): String = if (this == 'İ') "i\u0307" else lowercaseChar().toString()

@GoIntrinsic("unicode.IsUpper(\$0)")
public fun Char.isUpperCase(): Boolean

@GoIntrinsic("unicode.IsLower(\$0)")
public fun Char.isLowerCase(): Boolean

/**
 * The UTF-8 bytes of the string as a [ByteArray] **without a copy** (P-333, MK-01, ADR-0053): Go's `unsafe.Slice(unsafe.StringData(s), len(s))`. The bytes are the memory
 * of the string, which is read-only (a literal lives in read-only data): **never write to the array**, and do not hand it to code that does. Read-only uses (`bytes.equal`,
 * a parser reading `source[i]`, `w.write(s.unsafeBytes())`) save the copy of [encodeToByteArray]. Not Kotlin.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.UnsafeBytes(\$0)")
public fun String.unsafeBytes(): ByteArray

// ------------------------------------------------------------ P-501: Char and digits

/** The value of the decimal digit (of every script); else an `IllegalArgumentException`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.DigitToInt(\$0)")
public fun Char.digitToInt(): Int

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.DigitToIntRadix(\$0, \$1)")
public fun Char.digitToInt(radix: Int): Int

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.DigitToIntOrNil(\$0)")
public fun Char.digitToIntOrNull(): Int?

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.DigitToIntOrNilRadix(\$0, \$1)")
public fun Char.digitToIntOrNull(radix: Int): Int?

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.DigitToChar(\$0)")
public fun Int.digitToChar(): Char

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.DigitToCharRadix(\$0, \$1)")
public fun Int.digitToChar(radix: Int): Char

/** True for U+0000..U+001F and U+007F..U+009F. */
@GoIntrinsic("unicode.IsControl(\$0)")
public fun Char.isISOControl(): Boolean

@GoIntrinsic("unicode.ToTitle(\$0)")
public fun Char.titlecaseChar(): Char

/** Kotlin's `Char.titlecase()`: a `String`, `'ß'` is `"Ss"`. */
public inline fun Char.titlecase(): String = if (this == 'ß') "Ss" else titlecaseChar().toString()

/** As `==`; with [ignoreCase] also when the upper cases, or their lower cases, are equal (Kotlin's rule). */
public inline fun Char.equals(other: Char, ignoreCase: Boolean = false): Boolean {
    if (this == other) return true
    if (!ignoreCase) return false
    val a = uppercaseChar()
    val b = other.uppercaseChar()
    return a == b || a.lowercaseChar() == b.lowercaseChar()
}

/** The `Char` followed by the text: `c + "s"`. */
@GoIntrinsic("string(\$0) + \$1")
public operator fun Char.plus(other: String): String

/** The results of [transform] that are not null, for each code point. */
public inline fun <R : Any> String.mapNotNull(transform: (Char) -> R?): List<R> {
    val result = mutableListOf<R>()
    for (c in this) {
        val value = transform(c)
        if (value != null) {
            result.add(value!!)
        }
    }
    return result
}
