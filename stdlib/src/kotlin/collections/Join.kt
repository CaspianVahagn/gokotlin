@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.collections

import gokotlin.internal.GoIntrinsic

// `joinToString` (S2-05, P-469): inline over `List<T>`; linear in the length of the result. A `List<String>` without a `transform` is `strings.Join`;
// every other one writes into a `strings.Builder`, each element converted as a string template part would be (`Int` by `strconv`). An empty constant
// prefix or postfix is not written. The `transform` overload replaces the conversion by the lambda; it is a separate overload, not a nullable default,
// because `transform` has no nullable type yet (S3-09).

/** `strings.Join(list, separator)` (P-469). */
@PublishedApi
@GoIntrinsic("`strings`.Join(\$0, \$1)")
internal fun joinStrings(list: List<String>, separator: String): String

/** As the generic `joinToString`, in one call of Go's `strings.Join`. */
public inline fun List<String>.joinToString(separator: String = ", ", prefix: String = "", postfix: String = ""): String =
    prefix + joinStrings(this, separator) + postfix

public inline fun <T> List<T>.joinToString(separator: String = ", ", prefix: String = "", postfix: String = ""): String {
    val joined = StringBuilder()
    if (prefix != "") {
        joined.append(prefix)
    }
    for (i in 0 until size) {
        if (i > 0) {
            joined.append(separator)
        }
        joined.append("${this[i]}")
    }
    if (postfix != "") {
        joined.append(postfix)
    }
    return joined.toString()
}

public inline fun <T> List<T>.joinToString(
    separator: String = ", ",
    prefix: String = "",
    postfix: String = "",
    transform: (T) -> String,
): String {
    val joined = StringBuilder()
    if (prefix != "") {
        joined.append(prefix)
    }
    for (i in 0 until size) {
        if (i > 0) {
            joined.append(separator)
        }
        joined.append(transform(this[i]))
    }
    if (postfix != "") {
        joined.append(postfix)
    }
    return joined.toString()
}
