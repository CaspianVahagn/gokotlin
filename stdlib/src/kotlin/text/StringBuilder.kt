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

/** The text built by [builderAction] (`StringBuilder` receiver): the lambda is inlined, the builder is a local. */
public inline fun buildString(builderAction: StringBuilder.() -> Unit): String {
    val builder = StringBuilder()
    builder.builderAction()
    return builder.toString()
}
