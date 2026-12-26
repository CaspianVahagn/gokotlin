@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin

import gokotlin.internal.GoIntrinsic

public interface Comparable<in T> {
    public operator fun compareTo(other: T): Int
}

/** `a compareTo b` (P-642): the member is no `infix` function, this one is, as in Kotlin (`rt.Compare`). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Compare(\$0, \$1)")
public infix fun <T : Comparable<T>> T.compareTo(other: T): Int
