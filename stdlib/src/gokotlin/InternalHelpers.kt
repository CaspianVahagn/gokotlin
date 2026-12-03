@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package gokotlin.internal

// Helpers of the stdlib's own inline functions. They are public Kotlin because an inline function of `kotlin.*` that user code inlines must be able to
// name them, but they live here, in a package no program imports and nothing auto-imports, so they are not part of the `kotlin.*` API (Q200, P-22).

/** The value of [key], or the zero value of `V` when it is missing: the Go read `m[k]`, for the stdlib functions that know the key is there (or want the zero value). */
@GoIntrinsic("\$0[\$1]")
public fun <K, V> Map<K, V>.getOrZero(key: K): V

/** `rt.CopyInto`: the elements [startIndex, endIndex) of the array [source] go to [destination] from [destinationOffset]; the result is [destination] (`copyInto` of every array type). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CopyInto(\$0, \$1, \$2, \$3, \$4)")
public fun <A> arrayCopyInto(source: A, destination: A, destinationOffset: Int, startIndex: Int, endIndex: Int): A
