@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT")

package kotlin.text

import gokotlin.internal.GoIntrinsic

// `StringBuilder` is a Go `*strings.Builder` (TypeMapper). The appends are statements: their `StringBuilder` result (for chaining)
// cannot be used yet (Q63), as the Boolean of a `MutableList.add`.

public class StringBuilder {
    @GoIntrinsic("new(strings.Builder)")
    public constructor()

    /** A builder that holds [content] already (P-114, Q453); `StringBuilder(String)` of Kotlin, a copy of the text. */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.NewBuilder(\$0)")
    public constructor(content: String)

    @GoIntrinsic("\$0.WriteString(\$1)", statement = true)
    public fun append(value: String): StringBuilder

    @GoIntrinsic("\$0.WriteString(strconv.Itoa(\$1))", statement = true)
    public fun append(value: Int): StringBuilder

    @GoIntrinsic("\$0.WriteRune(\$1)", statement = true)
    public fun append(value: Char): StringBuilder

    /** P-432 (Q1089): the text Kotlin's `toString()` gives, as the string templates do (`Templates.toStringExpr`). */
    @GoIntrinsic("\$0.WriteString(strconv.FormatInt(\$1, 10))", statement = true)
    public fun append(value: Long): StringBuilder

    /** `1.0`, `NaN`, `1.0E10` as Kotlin prints them: `rt.FormatDouble` (the template's helper). */
    @GoIntrinsic("\$0.WriteString(`github.com/CaspianVahagn/gokotlin/rt`.FormatDouble(\$1))", statement = true)
    public fun append(value: Double): StringBuilder

    @GoIntrinsic("\$0.WriteString(`github.com/CaspianVahagn/gokotlin/rt`.FormatFloat(\$1))", statement = true)
    public fun append(value: Float): StringBuilder

    @GoIntrinsic("\$0.WriteString(strconv.FormatBool(\$1))", statement = true)
    public fun append(value: Boolean): StringBuilder

    /** The text of `toString()` of an `Any?`, `null` for null: the argument of an `Any?` parameter is already that text (`argFor`, as `println` gets it). */
    @GoIntrinsic("\$0.WriteString(\$1)", statement = true)
    public fun append(value: Any?): StringBuilder

    /** A `CharSequence` is the Go string (P-422, a `String?` is a `*string`): `null` for null (`rt.StrString`). */
    @GoIntrinsic("\$0.WriteString(`github.com/CaspianVahagn/gokotlin/rt`.StrString(\$1))", statement = true)
    public fun append(value: CharSequence?): StringBuilder

    @GoIntrinsic("\$0.WriteString(\$1 + \"\\n\")", statement = true)
    public fun appendLine(value: String): StringBuilder

    @GoIntrinsic("\$0.WriteString(\"\\n\")", statement = true)
    public fun appendLine(): StringBuilder

    /** A builder with room for [capacity] bytes (`Grow`). */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.NewBuilderCapacity(\$0)")
    public constructor(capacity: Int)

    @GoIntrinsic("\$0.WriteString(string(\$1))", statement = true)
    public fun append(value: CharArray): StringBuilder

    /** The bytes from [startIndex] until [endIndex] of [value] (P-501). */
    @GoIntrinsic("\$0.WriteString(\$1[\$2:\$3])", statement = true)
    public fun append(value: String, startIndex: Int, endIndex: Int): StringBuilder

    @GoIntrinsic("\$0.WriteString(\$1[\$2:\$3])", statement = true)
    public fun appendRange(value: String, startIndex: Int, endIndex: Int): StringBuilder

    @GoIntrinsic("\$0.WriteString(string(\$1[\$2:\$3]))", statement = true)
    public fun appendRange(value: CharArray, startIndex: Int, endIndex: Int): StringBuilder

    @GoIntrinsic("\$0.WriteString(strconv.Itoa(\$1) + \"\\n\")", statement = true)
    public fun appendLine(value: Int): StringBuilder

    @GoIntrinsic("\$0.WriteString(string(\$1) + \"\\n\")", statement = true)
    public fun appendLine(value: Char): StringBuilder

    @GoIntrinsic("\$0.WriteString(strconv.FormatInt(\$1, 10) + \"\\n\")", statement = true)
    public fun appendLine(value: Long): StringBuilder

    @GoIntrinsic("\$0.WriteString(`github.com/CaspianVahagn/gokotlin/rt`.FormatDouble(\$1) + \"\\n\")", statement = true)
    public fun appendLine(value: Double): StringBuilder

    @GoIntrinsic("\$0.WriteString(`github.com/CaspianVahagn/gokotlin/rt`.FormatFloat(\$1) + \"\\n\")", statement = true)
    public fun appendLine(value: Float): StringBuilder

    @GoIntrinsic("\$0.WriteString(strconv.FormatBool(\$1) + \"\\n\")", statement = true)
    public fun appendLine(value: Boolean): StringBuilder

    @GoIntrinsic("\$0.WriteString(\$1 + \"\\n\")", statement = true)
    public fun appendLine(value: Any?): StringBuilder

    @GoIntrinsic("\$0.WriteString(`github.com/CaspianVahagn/gokotlin/rt`.StrString(\$1) + \"\\n\")", statement = true)
    public fun appendLine(value: CharSequence?): StringBuilder

    @GoIntrinsic("\$0.WriteString(string(\$1) + \"\\n\")", statement = true)
    public fun appendLine(value: CharArray): StringBuilder

    // P-501: the changes that are no append rewrite the text (`rt/strutil`), so they are O(length); indexes are byte indexes (ADR-0061)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Insert(\$0, \$1, \$2)", statement = true)
    public fun insert(index: Int, value: String): StringBuilder

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Insert(\$0, \$1, strconv.Itoa(\$2))", statement = true)
    public fun insert(index: Int, value: Int): StringBuilder

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Insert(\$0, \$1, string(\$2))", statement = true)
    public fun insert(index: Int, value: Char): StringBuilder

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Insert(\$0, \$1, strconv.FormatInt(\$2, 10))", statement = true)
    public fun insert(index: Int, value: Long): StringBuilder

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Insert(\$0, \$1, `github.com/CaspianVahagn/gokotlin/rt`.FormatDouble(\$2))", statement = true)
    public fun insert(index: Int, value: Double): StringBuilder

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Insert(\$0, \$1, `github.com/CaspianVahagn/gokotlin/rt`.FormatFloat(\$2))", statement = true)
    public fun insert(index: Int, value: Float): StringBuilder

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Insert(\$0, \$1, strconv.FormatBool(\$2))", statement = true)
    public fun insert(index: Int, value: Boolean): StringBuilder

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Insert(\$0, \$1, \$2)", statement = true)
    public fun insert(index: Int, value: Any?): StringBuilder

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Insert(\$0, \$1, `github.com/CaspianVahagn/gokotlin/rt`.StrString(\$2))", statement = true)
    public fun insert(index: Int, value: CharSequence?): StringBuilder

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Insert(\$0, \$1, string(\$2))", statement = true)
    public fun insert(index: Int, value: CharArray): StringBuilder

    /** The characters in the opposite order; none is cut. */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Reverse(\$0)", statement = true)
    public fun reverse(): StringBuilder

    /** Removes the whole character that holds byte [index] (ADR-0061). */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.DeleteCharAt(\$0, \$1)", statement = true)
    public fun deleteCharAt(index: Int): StringBuilder

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Delete(\$0, \$1, \$2)", statement = true)
    public fun delete(startIndex: Int, endIndex: Int): StringBuilder

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Replace(\$0, \$1, \$2, \$3)", statement = true)
    public fun replace(startIndex: Int, endIndex: Int, value: String): StringBuilder

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.Replace(\$0, \$1, \$2, \$3)", statement = true)
    public fun setRange(startIndex: Int, endIndex: Int, value: String): StringBuilder

    /** `sb[i] = c`: the character that starts at byte [index]; an index inside a character throws `IllegalArgumentException` (ADR-0061). */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.SetCharAt(\$0, \$1, \$2)", statement = true)
    public operator fun set(index: Int, value: Char)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.SetCharAt(\$0, \$1, \$2)", statement = true)
    public fun setCharAt(index: Int, value: Char)

    /** The `Char` that starts at byte [index], as `toString()[index]` (the read functions work on `String()`, which copies nothing). */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.CharAt(\$0.String(), \$1)")
    public operator fun get(index: Int): Char

    @GoIntrinsic("strings.Index(\$0.String(), \$1)")
    public fun indexOf(string: String): Int

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.LastIndex(\$0.String(), \$1)")
    public fun lastIndexOf(string: String): Int

    @GoIntrinsic("strings.Contains(\$0.String(), \$1)")
    public operator fun contains(string: String): Boolean

    @GoIntrinsic("strings.ContainsRune(\$0.String(), \$1)")
    public operator fun contains(char: Char): Boolean

    @GoIntrinsic("\$0.String()[\$1:]")
    public fun substring(startIndex: Int): String

    @GoIntrinsic("\$0.String()[\$1:\$2]")
    public fun substring(startIndex: Int, endIndex: Int): String

    /** `length - 1`, a byte index. */
    @get:GoIntrinsic("\$0.Len() - 1")
    public val lastIndex: Int

    /** The number of bytes appended so far (P-335, MK-10): `Len()`, like `String.length` (D7). */
    @get:GoIntrinsic("\$0.Len()")
    public val length: Int

    /** True when nothing has been appended since the builder was made or emptied (P-257); `Len()` counts bytes, which is 0 exactly when the chars are. */
    @GoIntrinsic("\$0.Len() == 0")
    public fun isEmpty(): Boolean

    @GoIntrinsic("\$0.Len() != 0")
    public fun isNotEmpty(): Boolean

    /** Empties the builder (P-257, `Reset()`); like an append its `StringBuilder` result cannot be used yet (Q63). */
    @GoIntrinsic("\$0.Reset()", statement = true)
    public fun clear(): StringBuilder

    /**
     * Keeps the first [newLength] bytes (P-257, ADR-0020): `0` empties the builder, a length past the end appends `'\u0000'` bytes, a negative one throws an
     * `IndexOutOfBoundsException`. A cut inside a multi-byte character leaves its first bytes, as `substring` does.
     */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt/strutil`.SetLength(\$0, \$1)", statement = true)
    public fun setLength(newLength: Int)

    @GoIntrinsic("\$0.String()")
    public override fun toString(): String
}

/** Appends every value, each as `append` writes it. */
public inline fun StringBuilder.append(vararg value: Any?): StringBuilder {
    for (v in value) append(v)
    return this
}

/** The text built by [builderAction] (`StringBuilder` receiver): the lambda is inlined, the builder is a local. */
public inline fun buildString(builderAction: StringBuilder.() -> Unit): String {
    val builder = StringBuilder()
    builder.builderAction()
    return builder.toString()
}
