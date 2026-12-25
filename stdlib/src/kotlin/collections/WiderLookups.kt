@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.collections

import gokotlin.internal.GoIntrinsic
import gokotlin.internal.WiderElement
import kotlin.internal.OnlyInputTypes

// P-513: Kotlin's lookups with `@OnlyInputTypes`. The member of the collection is chosen when the element has the type of the collection; these take a
// wider or nullable one. The compiler replaces each call with a test of the element's type and the member, so the templates are never used.

@WiderElement
@GoIntrinsic("\$0")
public operator fun <@OnlyInputTypes T> Collection<T>.contains(element: T): Boolean

@WiderElement
@GoIntrinsic("\$0")
public operator fun <@OnlyInputTypes T> LinkedHashSet<T>.contains(element: T): Boolean

@WiderElement
@GoIntrinsic("\$0")
public fun <@OnlyInputTypes T> List<T>.indexOf(element: T): Int

@WiderElement
@GoIntrinsic("\$0")
public fun <@OnlyInputTypes T> List<T>.lastIndexOf(element: T): Int

@WiderElement
@GoIntrinsic("\$0")
public fun <@OnlyInputTypes T> MutableList<out T>.remove(element: T): Boolean

@WiderElement
@GoIntrinsic("\$0")
public fun <@OnlyInputTypes T> MutableSetLike<out T>.remove(element: T): Boolean

@WiderElement
@GoIntrinsic("\$0")
public fun <@OnlyInputTypes K, V> MapLike<out K, V>.containsKey(key: K): Boolean

@WiderElement
@GoIntrinsic("\$0")
public operator fun <@OnlyInputTypes K, V> MapLike<out K, V>.contains(key: K): Boolean

@WiderElement
@GoIntrinsic("\$0")
public operator fun <@OnlyInputTypes K, V> MapLike<out K, V>.get(key: K): V?

@WiderElement
@GoIntrinsic("\$0")
public fun <@OnlyInputTypes K, V> MutableMapLike<out K, V>.remove(key: K): V?
