@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT")

package kotlin

import gokotlin.internal.GoIntrinsic

public interface CharSequence

public class String : CharSequence, Comparable<String> {
    public operator fun plus(other: Any?): String
    public override fun compareTo(other: String): Int
}

/** Only meaningful as the source of a `for` loop: `for (c in "text")` ranges over the code points (a Go rune is a Kotlin `Char`, D5). */
public operator fun CharSequence.iterator(): kotlin.collections.CharIterator

// S2-06 proves the mechanism with these two; the rest of the String API is S2-07.
@GoIntrinsic("strings.ToUpper")
public fun String.uppercase(): String

@GoIntrinsic("strings.ToLower")
public fun String.lowercase(): String
