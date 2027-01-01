package gokotlin.backend.codegen

import org.jetbrains.kotlin.ir.expressions.IrSpreadElement
import org.jetbrains.kotlin.ir.expressions.IrVararg

/**
 * `Set` / `Map` whose keys a Go map cannot compare (a `List`, a class with its own `equals`, a `Double` ...) are `*rt.HashSet[E]` / `*rt.HashMap[K, V]`
 * (P-25, ADR-0043, `rt/hashmap.go`). Like the key structs of P-18 they have their own table of the operations that work: the Go form of each is a method
 * of the rt type, written in the template language of `@GoIntrinsic` so that the argument handling is the one of every other intrinsic. Any other
 * intrinsic on such a collection is reported, never generated wrong.
 */
object HashedCollections {
    /** The factories whose result is the hashed collection (there is no receiver to tell). */
    private val FACTORIES = mapOf(
        "setOf" to "`github.com/CaspianVahagn/gokotlin/rt`.HashSetOf[\$T0](\$0)",
        "mutableSetOf" to "`github.com/CaspianVahagn/gokotlin/rt`.HashSetOf[\$T0](\$0)",
        "hashSetOf" to "`github.com/CaspianVahagn/gokotlin/rt`.HashSetOf[\$T0](\$0)",
        "emptySet" to "`github.com/CaspianVahagn/gokotlin/rt`.HashSetOf[\$T0]()",
        "HashSet" to "`github.com/CaspianVahagn/gokotlin/rt`.HashSetOf[\$T0]()",
        "mapOf" to "`github.com/CaspianVahagn/gokotlin/rt`.HashMapOf[\$T0, \$T1](\$0)",
        "mutableMapOf" to "`github.com/CaspianVahagn/gokotlin/rt`.HashMapOf[\$T0, \$T1](\$0)",
        "hashMapOf" to "`github.com/CaspianVahagn/gokotlin/rt`.HashMapOf[\$T0, \$T1](\$0)",
        "emptyMap" to "`github.com/CaspianVahagn/gokotlin/rt`.HashMapOf[\$T0, \$T1]()",
        "HashMap" to "`github.com/CaspianVahagn/gokotlin/rt`.HashMapOf[\$T0, \$T1]()",
    )

    /** P-869: `setOf(x)` and `mapOf(k to v)`, which are never changed: the JVM does not ask the one element or key for its hash. */
    private val FACTORIES_OF_ONE = mapOf(
        "setOf" to "`github.com/CaspianVahagn/gokotlin/rt`.HashSetOfOne[\$T0](\$0)",
        "mapOf" to "`github.com/CaspianVahagn/gokotlin/rt`.HashMapOfOne[\$T0, \$T1](\$0)",
    )

    fun isFactory(name: String): Boolean = name in FACTORIES

    /** `HashMap(original)` of a hashed map: a new map with its entries (`maps.Clone` is for a Go map). */
    val COPY = IntrinsicSpec("\$0.Clone()", null)

    /** The factories of a `LinkedHashMap` / `LinkedHashSet` (P-506); the templates in the stdlib make the one for a key that Go compares, these the one for any other. */
    private val LINKED_FACTORIES = mapOf(
        "linkedMapOf" to "`github.com/CaspianVahagn/gokotlin/rt`.HashMapOf[\$T0, \$T1](\$0)",
        "LinkedHashMap" to "`github.com/CaspianVahagn/gokotlin/rt`.HashMapOf[\$T0, \$T1]()",
        "linkedSetOf" to "`github.com/CaspianVahagn/gokotlin/rt`.HashSetOf[\$T0](\$0)",
        "LinkedHashSet" to "`github.com/CaspianVahagn/gokotlin/rt`.HashSetOf[\$T0]()",
    )

    fun linkedFactory(name: String): IntrinsicSpec? = LINKED_FACTORIES[name]?.let { IntrinsicSpec(it, null) }

    private val SET = mapOf(
        "<get-size>" to IntrinsicSpec("\$0.Len()", null),
        "isEmpty" to IntrinsicSpec("\$0.Len() == 0", null),
        "contains" to IntrinsicSpec("\$0.Has(\$1)", null),
        "add" to IntrinsicSpec("\$0.Add(\$1)", null),
        "remove" to IntrinsicSpec("\$0.Remove(\$1)", null),
        "clear" to IntrinsicSpec("\$0.Clear()", null, statement = true),
        "asSequence" to IntrinsicSpec("\$0.All()", null), // P-857
        "withIndex" to IntrinsicSpec("`github.com/CaspianVahagn/gokotlin/rt`.IndexedIterable[\$T0](\$0)", null), // P-821: the set is an rt.Iterable itself
    )

    private val MAP = mapOf(
        "<get-size>" to IntrinsicSpec("\$0.Len()", null),
        "isEmpty" to IntrinsicSpec("\$0.Len() == 0", null),
        "containsKey" to IntrinsicSpec("\$0.Has(\$1)", null),
        "getOrDefault" to IntrinsicSpec("\$0.GetOrDefault(\$1, \$2)", null),
        "get" to IntrinsicSpec("\$0.Lookup(\$1)", null, refTarget = "\$0.GetRef(\$1)"),
        "getValue" to IntrinsicSpec("\$0.GetValue(\$1)", null),
        "getOrZero" to IntrinsicSpec("\$0.GetRef(\$1)", null),
        "<get-keys>" to IntrinsicSpec("\$0.Keys()", null),
        "<get-values>" to IntrinsicSpec("\$0.Values()", null),
        "<get-entries>" to IntrinsicSpec("\$0.Entries()", null),
        "put" to IntrinsicSpec("\$0.Put(\$1, \$2)", null, statement = true),
        "set" to IntrinsicSpec("\$0.Put(\$1, \$2)", null, statement = true),
        "remove" to IntrinsicSpec("\$0.Remove(\$1)", null, statement = true),
        "clear" to IntrinsicSpec("\$0.Clear()", null, statement = true),
    )

    /** The spec of the member or function [name] on a hashed `Set` ([set]) or `Map`, or null when it has no hashed form. */
    fun spec(name: String, set: Boolean): IntrinsicSpec? = (if (set) SET else MAP)[name]

    /** The spec of the factory [name] (`setOf`, `mapOf`, `HashMap` ...), or null. [elements]: its `vararg`, when it has one. */
    fun factory(name: String, elements: IrVararg?): IntrinsicSpec? {
        val one = elements?.elements?.singleOrNull()?.takeIf { it !is IrSpreadElement } != null
        return (FACTORIES_OF_ONE[name]?.takeIf { one } ?: FACTORIES[name])?.let { IntrinsicSpec(it, null) }
    }

    const val SUPPORTED = "supported are `m[k]`, `m[k] = v`, `k in s`, add, remove, put, containsKey, getOrDefault, getValue, size, isEmpty, clear, keys, values, entries, " +
        "the literals, for loops and everything written with them in the stdlib (toSet, distinct, groupBy, associateBy, filter, map ...)"
}
