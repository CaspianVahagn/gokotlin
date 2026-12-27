package kotlin.test

import gokotlin.internal.AsksArgument
import gokotlin.internal.GoIntrinsic
import kotlin.contracts.contract

/**
 * The assertions of `kotlin.test` (P-45, ADR-0031). All are ordinary inline Kotlin over `throw AssertionError(...)`: the error is raised at the call
 * (`//line` of the assertion), unwinds as a panic and is turned into a `t.Fatalf` by the `TestX` function that the backend generates. An assertion
 * therefore works in any function the test calls, not only in the test itself. Messages are `[message. ]expected:<..> but was:<..>`.
 */

/** The text that a message adds before the description of the failure: `message. `, nothing for null. */
public inline fun messagePrefix(message: String?): String = if (message == null) "" else message + ". "

/** Fails the test. */
public inline fun fail(): Nothing = throw AssertionError()

/** Fails the test with [message]. */
public inline fun fail(message: String?): Nothing = throw AssertionError(message)

/** Fails the test with [message], [cause] is the underlying exception. */
public inline fun fail(message: String?, cause: Throwable?): Nothing = throw AssertionError(message, cause)

/** Asserts that [expected] equals [actual] (`==`). */
public inline fun <T> assertEquals(expected: T, actual: T) {
    if (expected != actual) {
        throw AssertionError("expected:<" + expected + "> but was:<" + actual + ">")
    }
}

/** Asserts that [expected] equals [actual] (`==`). */
public inline fun <T> assertEquals(expected: T, actual: T, message: String?) {
    if (expected != actual) {
        throw AssertionError(messagePrefix(message) + "expected:<" + expected + "> but was:<" + actual + ">")
    }
}

/** Asserts that [actual] is within [absoluteTolerance] of [expected]. */
public inline fun assertEquals(expected: Double, actual: Double, absoluteTolerance: Double) {
    val diff = if (expected > actual) expected - actual else actual - expected
    if (!(diff <= absoluteTolerance) && expected != actual) {
        throw AssertionError("expected:<" + expected + "> (absolute tolerance <" + absoluteTolerance + ">) but was:<" + actual + ">")
    }
}

/** Asserts that [actual] is within [absoluteTolerance] of [expected]. */
public inline fun assertEquals(expected: Double, actual: Double, absoluteTolerance: Double, message: String?) {
    val diff = if (expected > actual) expected - actual else actual - expected
    if (!(diff <= absoluteTolerance) && expected != actual) {
        throw AssertionError(messagePrefix(message) + "expected:<" + expected + "> (absolute tolerance <" + absoluteTolerance + ">) but was:<" + actual + ">")
    }
}

/** Asserts that [illegal] differs from [actual]. */
public inline fun <T> assertNotEquals(illegal: T, actual: T) {
    if (illegal == actual) {
        throw AssertionError("illegal value:<" + actual + ">")
    }
}

/** Asserts that [illegal] differs from [actual]. */
public inline fun <T> assertNotEquals(illegal: T, actual: T, message: String?) {
    if (illegal == actual) {
        throw AssertionError(messagePrefix(message) + "illegal value:<" + actual + ">")
    }
}

/** Asserts that [actual] is true. */
public inline fun assertTrue(actual: Boolean) {
    contract { returns() implies actual }
    if (!actual) {
        throw AssertionError("expected:<true> but was:<false>")
    }
}

/** Asserts that [actual] is true. */
public inline fun assertTrue(actual: Boolean, message: String?) {
    contract { returns() implies actual }
    if (!actual) {
        throw AssertionError(messagePrefix(message) + "expected:<true> but was:<false>")
    }
}

/** Asserts that [actual] is false. */
public inline fun assertFalse(actual: Boolean) {
    contract { returns() implies !actual }
    if (actual) {
        throw AssertionError("expected:<false> but was:<true>")
    }
}

/** Asserts that [actual] is false. */
public inline fun assertFalse(actual: Boolean, message: String?) {
    contract { returns() implies !actual }
    if (actual) {
        throw AssertionError(messagePrefix(message) + "expected:<false> but was:<true>")
    }
}

/** Asserts that [actual] is null. */
public inline fun assertNull(actual: Any?) {
    if (actual != null) {
        throw AssertionError("expected:<null> but was:<" + actual + ">")
    }
}

/** Asserts that [actual] is null. */
public inline fun assertNull(actual: Any?, message: String?) {
    if (actual != null) {
        throw AssertionError(messagePrefix(message) + "expected:<null> but was:<" + actual + ">")
    }
}

/** Asserts that [expected] and [actual] are the same object (`===`: the same reference, or equal value-like values, as `===` compares them). */
public inline fun <T> assertSame(expected: T, actual: T) {
    if (expected !== actual) {
        throw AssertionError("Expected <" + expected + ">, actual <" + actual + "> is not same.")
    }
}

/** Asserts that [expected] and [actual] are the same object (`===`). */
public inline fun <T> assertSame(expected: T, actual: T, message: String?) {
    if (expected !== actual) {
        throw AssertionError(messagePrefix(message) + "Expected <" + expected + ">, actual <" + actual + "> is not same.")
    }
}

/** Asserts that [illegal] and [actual] are not the same object (`===`). */
public inline fun <T> assertNotSame(illegal: T, actual: T) {
    if (illegal === actual) {
        throw AssertionError("Expected not same as <" + actual + ">.")
    }
}

/** Asserts that [illegal] and [actual] are not the same object (`===`). */
public inline fun <T> assertNotSame(illegal: T, actual: T, message: String?) {
    if (illegal === actual) {
        throw AssertionError(messagePrefix(message) + "Expected not same as <" + actual + ">.")
    }
}

/** Asserts that [actual] is not null and returns it, smart-cast. */
public inline fun <T : Any> assertNotNull(actual: T?): T {
    contract { returns() implies (actual != null) }
    if (actual == null) {
        throw AssertionError("expected a non-null value, but was null")
    }
    return actual
}

/** Asserts that [actual] is not null and returns it, smart-cast. */
public inline fun <T : Any> assertNotNull(actual: T?, message: String?): T {
    contract { returns() implies (actual != null) }
    if (actual == null) {
        throw AssertionError(messagePrefix(message) + "expected a non-null value, but was null")
    }
    return actual
}

/** Asserts that [block] throws an exception and returns it. */
public inline fun assertFails(block: () -> Unit): Throwable {
    var thrown: Throwable? = null
    try {
        block()
    } catch (e: Throwable) {
        thrown = e
    }
    if (thrown == null) {
        throw AssertionError("Expected an exception to be thrown, but was completed successfully.")
    }
    return thrown
}

/** Asserts that [block] throws an exception and returns it; [message] is the prefix of the failure. */
public inline fun assertFails(message: String?, block: () -> Unit): Throwable {
    var thrown: Throwable? = null
    try {
        block()
    } catch (e: Throwable) {
        thrown = e
    }
    if (thrown == null) {
        throw AssertionError(messagePrefix(message) + "Expected an exception to be thrown, but was completed successfully.")
    }
    return thrown
}

/**
 * Asserts that [block] throws an exception of type [T] (or a subtype) and returns it. An exception of another type is reported as the failure,
 * with the exception as its cause. There is no `KClass` argument form: the type argument is the only form.
 */
public inline fun <reified T : Throwable> assertFailsWith(block: () -> Unit): T {
    var thrown: Throwable? = null
    try {
        block()
    } catch (e: Throwable) {
        thrown = e
    }
    if (thrown == null) {
        throw AssertionError("Expected an exception of the given type to be thrown, but was completed successfully.")
    }
    if (thrown !is T) {
        throw AssertionError("Expected an exception of the given type to be thrown, but was " + thrown, thrown)
    }
    return thrown
}

/** Asserts that [block] throws an exception of type [T] (or a subtype) and returns it; [message] is the prefix of the failure. */
public inline fun <reified T : Throwable> assertFailsWith(message: String?, block: () -> Unit): T {
    var thrown: Throwable? = null
    try {
        block()
    } catch (e: Throwable) {
        thrown = e
    }
    if (thrown == null) {
        throw AssertionError(messagePrefix(message) + "Expected an exception of the given type to be thrown, but was completed successfully.")
    }
    if (thrown !is T) {
        throw AssertionError(messagePrefix(message) + "Expected an exception of the given type to be thrown, but was " + thrown, thrown)
    }
    return thrown
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun <T> assertContentEquals(expected: Iterable<T>, actual: Iterable<T>) {
    val e = mutableListOf<T>()
    for (x in expected) e.add(x)
    val a = mutableListOf<T>()
    for (x in actual) a.add(x)
    if (e != a) {
        throw AssertionError(iterableDifference(e, a))
    }
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun <T> assertContentEquals(expected: Array<out T>, actual: Array<out T>) {
    if (!(expected contentEquals actual)) {
        throw AssertionError(arrayDifference(expected.asList(), actual.asList()))
    }
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun assertContentEquals(expected: IntArray, actual: IntArray) {
    if (!(expected contentEquals actual)) {
        throw AssertionError(arrayDifference(expected.toList(), actual.toList()))
    }
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun assertContentEquals(expected: LongArray, actual: LongArray) {
    if (!(expected contentEquals actual)) {
        throw AssertionError(arrayDifference(expected.toList(), actual.toList()))
    }
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun assertContentEquals(expected: DoubleArray, actual: DoubleArray) {
    if (!(expected contentEquals actual)) {
        throw AssertionError(arrayDifference(expected.toList().map { it.toString() }, actual.toList().map { it.toString() }))
    }
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun assertContentEquals(expected: ByteArray, actual: ByteArray) {
    if (!(expected contentEquals actual)) {
        throw AssertionError(arrayDifference(expected.toList(), actual.toList()))
    }
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun assertContentEquals(expected: CharArray, actual: CharArray) {
    if (!(expected contentEquals actual)) {
        throw AssertionError(arrayDifference(expected.toList(), actual.toList()))
    }
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun assertContentEquals(expected: BooleanArray, actual: BooleanArray) {
    if (!(expected contentEquals actual)) {
        throw AssertionError(arrayDifference(expected.toList(), actual.toList()))
    }
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun <T> assertContentEquals(expected: Iterable<T>, actual: Iterable<T>, message: String?) {
    val e = mutableListOf<T>()
    for (x in expected) e.add(x)
    val a = mutableListOf<T>()
    for (x in actual) a.add(x)
    if (e != a) {
        throw AssertionError(messagePrefix(message) + iterableDifference(e, a))
    }
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun <T> assertContentEquals(expected: Array<out T>, actual: Array<out T>, message: String?) {
    if (!(expected contentEquals actual)) {
        throw AssertionError(messagePrefix(message) + arrayDifference(expected.asList(), actual.asList()))
    }
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun assertContentEquals(expected: IntArray, actual: IntArray, message: String?) {
    if (!(expected contentEquals actual)) {
        throw AssertionError(messagePrefix(message) + arrayDifference(expected.toList(), actual.toList()))
    }
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun assertContentEquals(expected: LongArray, actual: LongArray, message: String?) {
    if (!(expected contentEquals actual)) {
        throw AssertionError(messagePrefix(message) + arrayDifference(expected.toList(), actual.toList()))
    }
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun assertContentEquals(expected: DoubleArray, actual: DoubleArray, message: String?) {
    if (!(expected contentEquals actual)) {
        throw AssertionError(messagePrefix(message) + arrayDifference(expected.toList().map { it.toString() }, actual.toList().map { it.toString() }))
    }
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun assertContentEquals(expected: ByteArray, actual: ByteArray, message: String?) {
    if (!(expected contentEquals actual)) {
        throw AssertionError(messagePrefix(message) + arrayDifference(expected.toList(), actual.toList()))
    }
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun assertContentEquals(expected: CharArray, actual: CharArray, message: String?) {
    if (!(expected contentEquals actual)) {
        throw AssertionError(messagePrefix(message) + arrayDifference(expected.toList(), actual.toList()))
    }
}

/** Asserts that the elements of [actual] equal those of [expected], in order. */
public inline fun assertContentEquals(expected: BooleanArray, actual: BooleanArray, message: String?) {
    if (!(expected contentEquals actual)) {
        throw AssertionError(messagePrefix(message) + arrayDifference(expected.toList(), actual.toList()))
    }
}

/** The message of kotlin.test for two iterables that differ (`rt.IterableDiff`). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.IterableDiff(\$0, \$1)")
@Suppress("NON_MEMBER_FUNCTION_NO_BODY")
public fun <T> iterableDifference(expected: List<T>, actual: List<T>): String

/** The message of kotlin.test for two arrays that differ (`rt.ArrayDiff`). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ArrayDiff(\$0, \$1)")
@Suppress("NON_MEMBER_FUNCTION_NO_BODY")
public fun <T> arrayDifference(expected: List<T>, actual: List<T>): String

/** Asserts that [iterable] contains [element] (P-466). */
@AsksArgument
public inline fun <T> assertContains(iterable: Iterable<T>, element: T, message: String? = null) {
    if (!iterable.any { it == element }) {
        throw AssertionError(messagePrefix(message) + "Expected the collection to contain the element.\nCollection <" + iterable + ">, element <" + element + ">.")
    }
}

/** Asserts that [set] contains [element] (a `Set` is no `Iterable` in Go) (P-466). */
public inline fun <T> assertContains(set: Set<T>, element: T, message: String? = null) {
    if (!(element in set)) {
        throw AssertionError(messagePrefix(message) + "Expected the collection to contain the element.\nCollection <" + set + ">, element <" + element + ">.")
    }
}

/** Asserts that [sequence] contains [element]; the sequence is read up to it (P-466). */
public inline fun <T> assertContains(sequence: Sequence<T>, element: T, message: String? = null) {
    if (!(element in sequence)) {
        throw AssertionError(messagePrefix(message) + "Expected the sequence to contain the element.\nElement <" + element + ">.")
    }
}

/** Asserts that [array] (a `vararg` too) contains [element] (P-466). */
public inline fun <T> assertContains(array: Array<out T>, element: T, message: String? = null) {
    if (!(element in array)) {
        throw AssertionError(messagePrefix(message) + "Expected the array to contain the element.\nArray <" + array.contentToString() + ">, element <" + element + ">.")
    }
}

/** Asserts that [map] has [key] (P-466). */
public inline fun <K, V> assertContains(map: MapLike<K, V>, key: K, message: String? = null) {
    if (!(map.containsKey(key))) {
        throw AssertionError(messagePrefix(message) + "Expected the map to contain the key.\nMap <" + map + ">, key <" + key + ">.")
    }
}

/** Asserts that [charSequence] contains [char] (P-466). */
public inline fun assertContains(charSequence: CharSequence, char: Char, message: String? = null) {
    if (!(charSequence.toString().contains(char))) {
        throw AssertionError(messagePrefix(message) + "Expected the char sequence to contain the char.\nCharSequence <" + charSequence.toString() + ">, char <" + char + ">.")
    }
}

/** Asserts that [charSequence] contains the text [other] (P-466). */
public inline fun assertContains(charSequence: CharSequence, other: CharSequence, message: String? = null) {
    if (!(charSequence.toString().contains(other.toString()))) {
        throw AssertionError(messagePrefix(message) + "Expected the char sequence to contain the substring.\nCharSequence <" + charSequence.toString() + ">, substring <" + other.toString() + ">.")
    }
}

/** Fails for two operands of `assertContentEquals` of which exactly one is null (the messages of kotlin.test); [expected] and [actual] are their texts. */
public inline fun failNullContents(typeName: String, expected: String?, actual: String?, message: String?): Nothing =
    if (expected == null) throw AssertionError(messagePrefix(message) + "Expected <null> " + typeName + ", actual <" + actual + ">.")
    else throw AssertionError(messagePrefix(message) + "Expected non-null " + typeName + " <" + expected + ">, actual <null>.")

/** As [assertContentEquals] for operands that may be null: two nulls are equal. */
public inline fun <T> assertContentEquals(expected: Iterable<T>?, actual: Iterable<T>?, message: String? = null) {
    if (expected != null && actual != null) {
        assertContentEquals(expected, actual, message)
    } else if (expected != null || actual != null) {
        failNullContents("Iterable", expected?.toList()?.toString(), actual?.toList()?.toString(), message)
    }
}

/** As [assertContentEquals] for operands that may be null: two nulls are equal. */
public inline fun <T> assertContentEquals(expected: Array<out T>?, actual: Array<out T>?, message: String? = null) {
    if (expected != null && actual != null) {
        assertContentEquals(expected, actual, message)
    } else if (expected != null || actual != null) {
        failNullContents("Array", expected?.contentToString(), actual?.contentToString(), message)
    }
}

/** As [assertContentEquals] for operands that may be null: two nulls are equal. */
public inline fun assertContentEquals(expected: IntArray?, actual: IntArray?, message: String? = null) {
    if (expected != null && actual != null) {
        assertContentEquals(expected, actual, message)
    } else if (expected != null || actual != null) {
        failNullContents("Array", expected?.contentToString(), actual?.contentToString(), message)
    }
}

/** As [assertContentEquals] for operands that may be null: two nulls are equal. */
public inline fun assertContentEquals(expected: LongArray?, actual: LongArray?, message: String? = null) {
    if (expected != null && actual != null) {
        assertContentEquals(expected, actual, message)
    } else if (expected != null || actual != null) {
        failNullContents("Array", expected?.contentToString(), actual?.contentToString(), message)
    }
}

/** As [assertContentEquals] for operands that may be null: two nulls are equal. */
public inline fun assertContentEquals(expected: DoubleArray?, actual: DoubleArray?, message: String? = null) {
    if (expected != null && actual != null) {
        assertContentEquals(expected, actual, message)
    } else if (expected != null || actual != null) {
        failNullContents("Array", expected?.contentToString(), actual?.contentToString(), message)
    }
}

/** As [assertContentEquals] for operands that may be null: two nulls are equal. */
public inline fun assertContentEquals(expected: ByteArray?, actual: ByteArray?, message: String? = null) {
    if (expected != null && actual != null) {
        assertContentEquals(expected, actual, message)
    } else if (expected != null || actual != null) {
        failNullContents("Array", expected?.contentToString(), actual?.contentToString(), message)
    }
}

/** As [assertContentEquals] for operands that may be null: two nulls are equal. */
public inline fun assertContentEquals(expected: CharArray?, actual: CharArray?, message: String? = null) {
    if (expected != null && actual != null) {
        assertContentEquals(expected, actual, message)
    } else if (expected != null || actual != null) {
        failNullContents("Array", expected?.contentToString(), actual?.contentToString(), message)
    }
}

/** As [assertContentEquals] for operands that may be null: two nulls are equal. */
public inline fun assertContentEquals(expected: BooleanArray?, actual: BooleanArray?, message: String? = null) {
    if (expected != null && actual != null) {
        assertContentEquals(expected, actual, message)
    } else if (expected != null || actual != null) {
        failNullContents("Array", expected?.contentToString(), actual?.contentToString(), message)
    }
}

/** Asserts that [value] is a [T] and returns it (MQ-005); the message names the value, not its class as kotlin.test does (no `KClass` of a run-time value). */
public inline fun <reified T> assertIs(value: Any?, message: String? = null): T {
    contract {
        returns() implies (value is T)
    }
    if (value !is T) {
        throw AssertionError(messagePrefix(message) + "Expected value to be of type <" + T::class.simpleName + ">, actual <" + value + ">.")
    }
    return value
}
