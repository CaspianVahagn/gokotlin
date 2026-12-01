package gokotlin

/**
 * What a generated Go binding stub (S5-04, the `.kt` files under `build/gokt/bindings/go`) stands for in Go: the information that the Kotlin signature does not keep and that the
 * call codegen of S5-07 needs. Every function, method, property and class of a stub carries one; user code does not write it.
 *
 * - [name]: the Go name (`ServeHTTP`; the Kotlin name is `serveHTTP`). Empty for the synthesised members (`recv = "copy"`).
 * - [pkg]: the import path of the Go package (`net/http`).
 * - [recv]: how a method is called: `"value"` (the receiver is a `T`), `"pointer"` (a `*T`), `"interface"` (a method of a Go interface), `"zero"` (the
 *   constructor of a struct class: the zero value `T{}`), `"copy"` (the `copy()` of a struct class: a Go struct copy), `"call"` (the `invoke` of a named function type: calling
 *   the func value), `""` for a function, a field, a variable or a constant. A promoted method of an embedded field has [via] set.
 * - [error]: the Go function's last result is an `error`, which the stub turns into a thrown `GoError` (the Kotlin result type is what comes before it).
 * - [asResult]: this is the `fResult` twin of a function whose last result is an `error`: it returns a `Result` instead of throwing.
 * - [results]: how many Go results the function has (a stub returns `Unit`, the value, a `Pair` or a `Triple` for 0, 1, 2, 3 of them, the error not counted).
 * - [via]: the embedded field (`Reader`) through which a method or field is promoted, empty when it is declared by the type itself.
 */
@Target(
    AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY, AnnotationTarget.CONSTRUCTOR,
)
public annotation class GoName(
    val name: String = "",
    val pkg: String = "",
    val recv: String = "",
    val error: Boolean = false,
    val asResult: Boolean = false,
    val results: Int = 0,
    val via: String = "",
)
