@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.text

// P-504 (ADR-0063): `format` is translated by the compiler (FormatLowering), these declarations have no Go function. The format is a constant.

/** The text of this constant format, in Java's syntax, with [args]; numbers are written as with `Locale.ROOT`. */
public fun String.format(vararg args: Any?): String

/** `format.format(*args)`. */
public fun String.Companion.format(format: String, vararg args: Any?): String
