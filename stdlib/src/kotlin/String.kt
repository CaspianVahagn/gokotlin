@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT")

package kotlin

import gokotlin.internal.GoIntrinsic
import gokotlin.internal.caseInsensitiveOrder

public interface CharSequence

public class String : CharSequence, Comparable<String> {
    public operator fun plus(other: Any?): String
    public override fun compareTo(other: String): Int

    /** `a.equals(b)` of two strings is `a == b` (P-500). */
    @GoIntrinsic("\$0 == \$1")
    public fun equals(other: String): Boolean

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.EqualsOrNil(\$0, \$1)")
    public fun equals(other: String?): Boolean

    // D7: the length and the index are in bytes (`len`, Go indexing); `s[i]` is the `Char` (code point) that starts at byte `i` (ADR-0020; a continuation byte is U+FFFD, an index out of range is an IndexOutOfBoundsException).
    @get:GoIntrinsic("len(\$0)")
    public val length: Int

    @GoIntrinsic("len(\$0) == 0")
    public fun isEmpty(): Boolean

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.CharAt(\$0, \$1)")
    public operator fun get(index: Int): Char

    public companion object
}

/** `for (c in "text")` ranges over the code points (a Go rune is a Kotlin `Char`, D5); as a value the iterator walks a copy of them. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SliceIterable[rune]([]rune($0)).Iterator()")
public operator fun CharSequence.iterator(): kotlin.collections.Iterator<Char>

// S2-06 proves the mechanism with these two; the rest of the String API is S2-07.
@GoIntrinsic("strings.ToUpper")
public fun String.uppercase(): String

@GoIntrinsic("strings.ToLower")
public fun String.lowercase(): String

/** The order of `compareTo(other, ignoreCase = true)` (P-502): code point by code point, in upper case and then lower case, as Kotlin/JVM does it `Char` by `Char`. */
public inline val String.Companion.CASE_INSENSITIVE_ORDER: Comparator<String> get() = caseInsensitiveOrder()

/** The `Char` of the code point [code], 0 .. 0x10FFFF (P-501); else an `IllegalArgumentException`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.CharOf(\$0)")
public fun Char(code: Int): Char
