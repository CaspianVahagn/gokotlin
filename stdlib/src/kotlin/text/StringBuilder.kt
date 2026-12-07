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

    @GoIntrinsic("\$0.WriteString(\$1 + \"\\n\")", statement = true)
    public fun appendLine(value: String): StringBuilder

    @GoIntrinsic("\$0.WriteString(\"\\n\")", statement = true)
    public fun appendLine(): StringBuilder

    @GoIntrinsic("\$0.String()")
    public override fun toString(): String
}

/** The text built by [builderAction] (`StringBuilder` receiver): the lambda is inlined, the builder is a local. */
public inline fun buildString(builderAction: StringBuilder.() -> Unit): String {
    val builder = StringBuilder()
    builder.builderAction()
    return builder.toString()
}
