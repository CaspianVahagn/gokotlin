package gokotlin.driver.stubgen

/**
 * Go name -> Kotlin name (docs/spec/06-go-interop.md#stub-mapping): packages `net/http` -> `go.net.http`, functions, methods, fields and variables lowerCamel,
 * types and constants unchanged, a Kotlin hard keyword in backticks. Pure functions of the name.
 */
object NameMapper {
    /** The Kotlin hard keywords (a soft keyword is a valid identifier everywhere a stub writes one). */
    val KEYWORDS: Set<String> = linkedSetOf(
        "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in", "interface", "is", "null", "object", "package", "return",
        "super", "this", "throw", "true", "try", "typealias", "typeof", "val", "var", "when", "while",
    )

    private val BUILTIN_TYPES = setOf(
        "Int", "Long", "Short", "Byte", "UInt", "ULong", "UShort", "UByte", "Float", "Double", "Boolean", "Char", "String", "Any", "Unit", "Nothing",
        "Pair", "Triple", "List", "Map", "Set", "Result", "Array", "ByteArray", "Comparable", "GoError",
    )

    /** A type parameter of a stub (P-26, Q404): a Go name that is a Kotlin type (`Int` of `rand.N[Int intType]`) would hide it in the signature, so it gets a trailing `_`. */
    fun typeParam(name: String): String = escape(if (name in BUILTIN_TYPES) name + "_" else name)

    /** A name as an identifier: a keyword or a name with a character Kotlin does not allow is written in backticks. */
    fun escape(name: String): String =
        if (name in KEYWORDS || name.isEmpty() || !name[0].let { it.isLetter() || it == '_' } || name.any { !(it.isLetterOrDigit() || it == '_') } || name == "_") "`${name.replace('`', '_')}`" else name

    /**
     * `ServeHTTP` -> `serveHTTP`, `URL` -> `url`, `HTTPServer` -> `httpServer`, `NewRequest` -> `newRequest`, `ID` -> `id`: the leading run of capitals
     * is lowered, except its last capital when a lower-case letter follows (it starts the next word).
     */
    fun lowerCamel(name: String): String {
        if (name.isEmpty() || !name[0].isUpperCase()) return name
        var run = 0
        while (run < name.length && name[run].isUpperCase()) run++
        val lower = when {
            run == name.length -> run                 // `URL`, `ID`
            run == 1 -> 1                              // `Get`
            name[run].isLetter() || name[run].isDigit() -> run - 1  // `HTTPServer`: `HTTP` lowered but `S` kept
            else -> run                                // `URL_`, `ID2`: no word follows
        }
        return name.substring(0, lower).lowercase() + name.substring(lower)
    }

    /** A parameter name: blank (`""`, `_`) names are `p<index>`; a keyword is escaped. */
    fun param(name: String, index: Int): String = if (name.isEmpty() || name == "_") "p$index" else escape(name)

    /** The Kotlin package of a Go import path: `net/http` -> `go.net.http`, `github.com/google/uuid` -> `go.github.com.google.uuid`. */
    fun kotlinPackage(importPath: String): String =
        "go." + importPath.split('/').joinToString(".") { seg -> seg.split('.').joinToString(".") { part -> escape(sanitize(part)) } }

    /** The same package unescaped, for the file name and for messages. */
    fun packagePath(importPath: String): String = importPath

    /** Characters that are not allowed in an identifier become `_`; a leading digit gets a `_` in front. */
    fun sanitize(part: String): String {
        val s = part.map { if (it.isLetterOrDigit() || it == '_') it else '_' }.joinToString("")
        return if (s.isEmpty() || s[0].isDigit()) "_$s" else s
    }

    /** `go.net.http.Request` (a type of another package), or the bare name inside its own package. */
    fun qualified(pkg: String, name: String, from: String?): String =
        if (pkg == from) escape(name) else kotlinPackage(pkg) + "." + escape(name)
}
