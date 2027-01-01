@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "WRONG_MODIFIER_TARGET")

package gokotlin.internal

// Helpers of the stdlib's own inline functions. They are public Kotlin because an inline function of `kotlin.*` that user code inlines must be able to
// name them, but they live here, in a package no program imports and nothing auto-imports, so they are not part of the `kotlin.*` API (Q200, P-22).

/** The value of [key], or the zero value of `V` when it is missing: the Go read `m[k]`, for the stdlib functions that know the key is there (or want the zero value). */
@GoIntrinsic("\$0[\$1]")
public fun <K, V> Map<K, V>.getOrZero(key: K): V

@GoIntrinsic("\$0.GetRef(\$1)")
public fun <K, V> LinkedHashMap<K, V>.getOrZero(key: K): V

/** P-876: `groups[key] = listWithAppended(groups.getOrZero(key), element)` of a map that asks a key for its hash; the compiler puts it there (HashOnceLowering). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.AppendTo(\$0, \$1, \$2)", statement = true)
public fun <K, T> appendTo(groups: MutableMap<K, List<T>>, key: K, element: T)

/** P-876: the list of [key] in [groups], a new empty one when the key has none, for an element whose lambda runs after the key is looked up. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.GroupOf(\$0, \$1)")
public fun <K, T> groupOf(groups: MutableMap<K, List<T>>, key: K): MutableList<T>

/** P-876: the new set or map that `toSet()` and `toMap()` fill, of keys that are asked for their hash: nobody changes the result (HashOnceLowering). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ReadOnlyHashSet[\$T0]()")
public fun <T> readOnlyHashSet(): MutableSet<T>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ReadOnlyHashMap[\$T0, \$T1]()")
public fun <K, V> readOnlyHashMap(): MutableMap<K, V>

/** For the bodies over a [MapLike] (P-506): the compiler takes the `getOrZero` of the type of the argument. */
public fun <K, V> MapLike<K, V>.getOrZero(key: K): V

/** `rt.CopyInto`: the elements [startIndex, endIndex) of the array [source] go to [destination] from [destinationOffset]; the result is [destination] (`copyInto` of every array type). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CopyInto(\$0, \$1, \$2, \$3, \$4)")
public fun <A> arrayCopyInto(source: A, destination: A, destinationOffset: Int, startIndex: Int, endIndex: Int): A

/**
 * P-06: the one primitive of the stdlib's sequences. [producer] is the body of a Go `iter.Seq`: it is handed `yield` and calls it for each element,
 * stopping as soon as `yield` returns false. The Go function literal `func(yield func(T) bool) { ... }` is the sequence itself (the types are
 * assignable), so this is the identity. The producer runs on each iteration of the sequence, not when it is built.
 */
@GoIntrinsic("\$0")
public fun <T> seq(producer: ((T) -> Boolean) -> Unit): kotlin.sequences.Sequence<T>

/** P-505: Go's `yield(value)` of a `sequence { }` block: false when the consumer has stopped. SequenceScopeLowering makes `scope.yield(value)` this call and returns on false. */
@GoIntrinsic("\$0(\$1)")
public fun <T> push(scope: kotlin.sequences.SequenceScope<T>, value: T): Boolean

/** P-505: `sequence(block)` of a block that is a value (a variable, a reference): its Go function returns false when the consumer has stopped (SequenceScopeLowering). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqOfBlock(\$0)")
public fun <T> seqOfBlock(block: (kotlin.sequences.SequenceScope<T>) -> Boolean): kotlin.sequences.Sequence<T>

/** P-505: the value next to `false` in `return *new(T), false`, the end of a helper of `SequenceScope` with a result when the consumer has stopped; nobody reads it. */
@GoIntrinsic("*new(\$T0)")
public fun <T> noValue(): T

/**
 * Internal bridge, use `gokotlin.concurrent.runSuspending` (P-100, ADR-0039): calls the suspend [block] with the Go context [ctx] as its `ctx`, `block(ctx)` in Go.
 * The type [C] is the one the value goes to, the bound stub's `go.context.Context` (this package cannot see the stubs, as for `goContext<C>()`).
 */
@GoIntrinsic("\$1(\$0)", unitTarget = "\$1(\$0)")
public fun <C, T> callSuspending(ctx: C, block: suspend () -> T): T

/**
 * P-142: the call of a lambda of a fused collection chain. `CollectionChainFusion` builds one loop for `xs.filter { }.map { }` and applies each lambda to the
 * element of that loop through these, so the IR inliner splices the lambda in as it does for the stdlib's own transforms (no closure, the lambda's lines kept).
 */
public inline fun <T, R> fusedApply(value: T, block: (T) -> R): R = block(value)

/** P-142: as [fusedApply] for a lambda of two parameters (`mapIndexed`, `fold`, `reduce`). */
public inline fun <A, B, R> fusedApply2(first: A, second: B, block: (A, B) -> R): R = block(first, second)

/** P-143: the element of a fused `withIndex()` stage that a later stage uses as a whole (`rt.IndexedValue[T]{Index: i, Value: x}`, the Go struct value of [IndexedValue]). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.IndexedValue[\$T0]{Index: \$0, Value: \$1}")
public fun <T> indexedValue(index: Int, value: T): IndexedValue<T>

/**
 * P-308 (GK-116): Go's `append(fresh, elements...)` as a new `MutableList`: the elements are appended to [fresh] itself, which `append` may extend in place. Only for a
 * list that nothing else holds, the result of a Go function that returns a new slice on every call (`os.Environ()` of `gokotlin.exec`'s `inheritEnv`); any other list
 * takes `toMutableList()` first. A spread argument (`*xs`) is appended as it is (`append(fresh, xs...)`: append copies the elements).
 */
@GoIntrinsic("&append(\$0, \$1)")
public fun <T> appendToFresh(fresh: List<T>, vararg elements: T): MutableList<T>

/** P-308: [appendToFresh] for the elements of a list: `append(fresh, elements...)`. */
@GoIntrinsic("&append(\$0, \$1...)")
public fun <T> appendAllToFresh(fresh: List<T>, elements: List<T>): MutableList<T>

/**
 * P-308: `rt.Check(err)`, a Go `error` that an extension throws as the error of a Go call is thrown (`rt.Check(rows.Err())` of `gokotlin.sql`, `rt.Check(scanner.Err())` of
 * `gokotlin.fs`'s `forEachLine`): a Kotlin exception that Go returned as the error as it is, any other error as a `GoError`. Called with the `err()` of a Go value, the
 * argument is that Go call itself.
 */
@gokotlin.GoName(name = "Check", pkg = "github.com/CaspianVahagn/gokotlin/rt", params = "error")
public external fun checkGoError(err: GoError?)

/** P-868: `rt.WrapError(err)`, the exception of a Go error value ([asGoError]). */
@gokotlin.GoName(name = "WrapError", pkg = "github.com/CaspianVahagn/gokotlin/rt", params = "error", results = 1)
public external fun wrapGoError(err: GoErrorValue): GoError

// P-484: the argument checks of the stdlib (rt/args.go). IntrinsicLowering writes no call for one that constants prove to pass.

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckElementCount(\$0)")
public fun checkElementCount(n: Int)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckCharCount(\$0)")
public fun checkCharCount(n: Int)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckRepeatCount(\$0)")
public fun checkRepeatCount(n: Int)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckChunkSize(\$0)")
public fun checkChunkSize(size: Int)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckWindowSize(\$0)")
public fun checkWindowSize(size: Int)

/** The check of `windowed(size, step)`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckWindowSizeStep(\$0, \$1)")
public fun checkWindowSizeStep(size: Int, step: Int)

/** The check of the bounds of `binarySearch`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckSearchRange(\$0, \$1, \$2)")
public fun checkRange(fromIndex: Int, toIndex: Int, size: Int)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckCapacity(\$0)")
public fun checkCapacity(n: Int)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckInitialCapacity(\$0)")
public fun checkInitialCapacity(n: Int)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckSubList(\$0, \$1)")
public fun checkSubList(fromIndex: Int, toIndex: Int)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckCopyRange(\$0, \$1)")
public fun checkCopyRange(fromIndex: Int, toIndex: Int)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckDecodeRange(\$0, \$1)")
public fun checkDecodeRange(startIndex: Int, endIndex: Int)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckFill(\$0, \$1, \$2)")
public fun checkFill(fromIndex: Int, toIndex: Int, size: Int)

/** The bytes of the code point that starts at byte [at] of [text], 1 for an invalid one: how far `for (c in text)` went (P-495). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.RuneWidth(\$0, \$1)")
public fun runeWidth(text: String, at: Int): Int

/** The last code point of [text], which is not empty (P-516). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.LastChar(\$0)")
public fun lastChar(text: String): Char

/**
 * P-513: marks the extensions of `kotlin.collections` that take a wider or nullable element type than the collection holds (`x in xs` of an `Int?` [x]
 * and a `List<Int>`). Every call is rewritten to the member (`x != null && xs.contains(x)`), so no call of them reaches the Go.
 */
@Target(AnnotationTarget.FUNCTION)
public annotation class WiderElement

/**
 * P-712: marks a function that walks its receiver with `x == element` where Kotlin's own compares `element == x`: the one whose `equals` runs. It shows only for an `equals` that does
 * something for null, and in a program with such a class the compiler turns the comparison round.
 */
@Target(AnnotationTarget.FUNCTION)
public annotation class AsksArgument

/** P-712: marks `List<T>.minus(element)`, which asks the `equals` of `element` (`indexOf`) where Kotlin asks the elements: a program where that shows calls [minusAsked]. */
@Target(AnnotationTarget.FUNCTION)
public annotation class AsksElements

/** `rt.CaseInsensitiveOrder`, behind `String.CASE_INSENSITIVE_ORDER` (P-502). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CaseInsensitiveOrder")
public fun caseInsensitiveOrder(): Comparator<String>

// P-500: the text functions with ignoreCase (rt/strutil/fold.go)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.HasPrefixIgnoreCase(\$0, \$1)")
public fun hasPrefixIgnoreCase(s: String, prefix: String): Boolean

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.HasSuffixIgnoreCase(\$0, \$1)")
public fun hasSuffixIgnoreCase(s: String, suffix: String): Boolean

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ContainsIgnoreCase(\$0, \$1)")
public fun containsIgnoreCase(s: String, sub: String): Boolean

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.IndexIgnoreCaseFrom(\$0, \$1, \$2)")
public fun indexIgnoreCase(s: String, sub: String, start: Int): Int

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.LastIndexIgnoreCase(\$0, \$1)")
public fun lastIndexIgnoreCase(s: String, sub: String): Int

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.EqualIgnoreCase(\$0, \$1)")
public fun equalIgnoreCase(a: String, b: String): Boolean

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ReplaceIgnoreCase(\$0, \$1, \$2)")
public fun replaceIgnoreCase(s: String, old: String, new: String): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.ReplaceFirstIgnoreCase(\$0, \$1, \$2)")
public fun replaceFirstIgnoreCase(s: String, old: String, new: String): String

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CompareIgnoreCase(\$0, \$1)")
public fun compareIgnoreCase(a: String, b: String): Int

/** The bytes of the last code point of [text] (P-500), 1 for an invalid last byte. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.LastRuneWidth(\$0)")
public fun lastRuneWidth(text: String): Int

/** P-647: what a `tryReceive()` whose value nothing uses becomes: a `select` that takes a value when one is there. */
public inline fun <T> RecvChan<T>.dropReceive() {
    select {
        onReceive(this@dropReceive) { }
        default { }
    }
}

/** [dropReceive] of a channel of a struct by value (`time.After`, `Ticker.C`). */
@kotlin.internal.LowPriorityInOverloadResolution
public inline fun <T> RecvValChan<T>.dropReceive() {
    select {
        onReceive(this@dropReceive) { }
        default { }
    }
}

/** P-712, P-716: `list - element` that asks the `equals` of the elements, as Kotlin's: a new list without the first one that is equal to [element]. */
public inline fun <T> minusAsked(list: List<T>, element: T): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(list.size)
    var removed = false
    for (x in list) {
        if (!removed && x == element) {
            removed = true
        } else {
            result.add(x)
        }
    }
    return result
}

/** `rt.Unwiden`: the iterator of a type `T` behind the view that an `iterator()` with a narrower result returns (P-722, CovariantIteratorLowering). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Unwiden[\$T0](\$0)")
public fun <T, V> unwiden(iterator: V): T

/** P-832: the list [xs] of `Nothing`, which is always empty (or null, as the result then), as the list of `T` that a call expects; the compiler puts it there (NothingElements). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.WidenList[\$T0](\$0)")
public fun <T> emptyAs(xs: List<Nothing>?): List<T>

/** P-849: [emptyAs] for a set [xs] of `Nothing`, which is always empty. */
public inline fun <T> emptySetAs(xs: Set<Nothing>): Set<T> = emptySet<T>()

/** P-870: [emptyAs] for a deque [xs] of `Nothing`, which is always empty. */
public inline fun <T> emptyDequeAs(xs: ArrayDeque<Nothing>): List<T> = emptyList<T>()

/** P-877: [emptyAs] for any other `Iterable` of `Nothing`: a view, since the `iterator()` of a class may have an effect. It runs when the function walks [xs], as often as on the JVM. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.WidenIterable[\$T0](\$0)")
public fun <T> emptyIterableAs(xs: Iterable<Nothing>?): Iterable<T>

/** P-885: [emptyAs] for a sequence of `Nothing`: a lazy one, since what makes its elements may have an effect (`seq.map { error("no") }`). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqNever[\$T0](\$0)")
public fun <T> emptySequenceAs(xs: Sequence<Nothing>): Sequence<T>
