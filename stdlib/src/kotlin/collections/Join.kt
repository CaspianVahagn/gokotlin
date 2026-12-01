package kotlin.collections

// `joinToString` (S2-05): inline over `List<T>`; the text is built in a local with `+`, each element converted as a string template
// part would be (`Int` by `strconv`, `String` as it is). The `transform` overload replaces that conversion by the lambda. It is a
// separate overload, not a nullable default, because `transform` has no nullable type yet (S3-09). A `strings.Builder` is the
// S2-07 `buildString` form; the concatenation is quadratic in the length of the result.

public inline fun <reified T> List<T>.joinToString(separator: String = ", ", prefix: String = "", postfix: String = ""): String {
    var result = prefix
    for (i in 0 until size) {
        if (i > 0) {
            result += separator
        }
        result += this[i]
    }
    return result + postfix
}

public inline fun <reified T> List<T>.joinToString(
    separator: String = ", ",
    prefix: String = "",
    postfix: String = "",
    transform: (T) -> String,
): String {
    var result = prefix
    for (i in 0 until size) {
        if (i > 0) {
            result += separator
        }
        result += transform(this[i])
    }
    return result + postfix
}
