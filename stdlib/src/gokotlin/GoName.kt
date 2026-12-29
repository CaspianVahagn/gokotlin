package gokotlin

/**
 * **In your own code** (P-37, ADR-0030 #4): `@GoName("ParseUser")` is the Go name of a function, property, class, constructor or member, at its declaration and at every use, also from
 * another Kotlin package. [name] must be an exported Go identifier (an upper case first letter, then letters, digits and `_`; not a Go keyword) and unique in its package (members: in their
 * class); an override takes the name of the member it overrides. Use it where the compiler would otherwise number or mangle an exported name (`Show_Int`, `Counter_2`): in export mode
 * (`gokt build --export-check`) that is an error. The other parameters belong to the stubs below and are an error in user code.
 *
 * **In a binding stub** (below):
 *
 * What a generated Go binding stub (S5-04, the `.kt` files under `build/gokt/bindings/go`) stands for in Go: the information that the Kotlin signature does not keep and that the
 * call codegen of S5-07 needs. Every function, method, property and class of a stub carries one; user code writes only [name].
 *
 * - [name]: the Go name (`ServeHTTP`; the Kotlin name is `serveHTTP`). Empty for the synthesised members (`recv = "copy"`).
 * - [pkg]: the import path of the Go package (`net/http`).
 * - [recv]: how a method is called: `"value"` (the receiver is a `T`), `"pointer"` (a `*T`), `"interface"` (a method of a Go interface), `"zero"` (the
 *   constructor of a struct class: the zero value `T{}`), `"make"` / `"empty"` (the constructor of a defined map / slice type: `make(T)` / `T{}`, P-158), `"copy"` (the `copy()` of a struct class: a Go struct copy), `"call"` (the `invoke` of a named function type: calling
 *   the func value), `"package"` (the `` `package` `` object of a stub, P-295, ADR-0051: the Go package as a qualifier, `import go.crypto.sha256` then `sha256.new()`; its members
 *   are the package's functions, variables and constants once more, and the compiler calls the top-level ones), `"range"` (the `iterator()` of a defined map / slice type, P-316:
 *   only the source of a `for` loop, which is Go's `range` over the value; its other map / slice members are `@GoIntrinsic` templates), `"elements"` (P-799: the constructor of a
 *   defined slice type from a Kotlin list or `ByteArray`, and the `toList()` / `toByteArray()` that reads it back; its `add` is a `"pointer"` method with the [name] `append`), `""` for a function, a field, a variable or a constant. A promoted method of an embedded field has [via] set.
 * - [error]: the Go function's last result is an `error`, which the stub turns into a thrown `GoError` (the Kotlin result type is what comes before it).
 * - [asResult]: this is the `fResult` twin of a function whose last result is an `error`: it returns a `Result` instead of throwing.
 * - [results]: how many Go results the function has (a stub returns `Unit`, the value, a `Pair` or a `Triple` for 0, 1, 2, 3 of them, the error not counted).
 * - [params]: one conversion per Go parameter (a variadic one by its element type), comma separated, empty when no parameter needs one; [returns] the same for the Go results (the
 *   `error` not counted; a field or variable has one). A conversion is the difference between the Go type and what Kotlin holds: `val` (a Go struct by value; Kotlin holds a pointer),
 *   `bytes` (`[]byte`; Kotlin holds `[]int8`), `error` (an `error` value; Kotlin holds a `GoError`), a Go integer type that has no Kotlin counterpart (`int32`, `uint8`, `uint64`),
 *   `!` (a type that no conversion handles: the call is reported as unsupported), empty (the same Go type).
 * - [typeParams]: one token per Go type parameter, comma separated, empty when all are plain (P-26, ADR-0025 amendment): how the Go type argument is written from the Kotlin one. `""` the Go type of the Kotlin
 *   argument (a class is its pointer `*Config`: the Go signature uses the parameter bare, `slices.SortFunc[[]*Config, *Config]`); `*` a class is written as the struct `Config` (the signature uses the parameter only
 *   as `*T`: `atomic.Pointer[Config]`, Kotlin's `Config?` is that `*Config`); `!` both uses in one signature (a class argument is reported); `[]E` / `map[K]V` a type parameter with a core type
 *   (`S ~[]E`) that the Kotlin signature does not have: the slice / map type of the Go type arguments of E / K and V. Only the plain and `*` / `!` tokens stand for a Kotlin type parameter, in order.
 * - [pkgName]: the package clause name of [pkg] when it is not what the import path suggests (its last element, a `/vN` element skipped): `tea` for `charm.land/bubbletea/v2`, `yaml` for `gopkg.in/yaml.v3` (P-103). It is the qualifier the generated Go writes.
 * - [via]: the embedded field (`Reader`) through which a method or field is promoted, empty when it is declared by the type itself.
 * - [nonNull]: the value results (0-based, comma separated; `0` for a field or variable) that the stub declares non-null although Go may hand back `nil` there (P-160, ADR-0048): the `T` of a
 *   `(T, error)` result, a symbol of `bind.nonNull` in `gokt.yaml` (`context.Background`), a defined func type that a function of its own package makes (`progress.WithWidth`). The call checks each of
 *   them on the Go value, so that a `nil` is a `NullPointerException` at the call (naming the Go declaration), not a nil dereference later. Empty: nothing to check.
 * - [underlying]: the underlying type (`int64`) of the class of a defined Go number, string or bool type (`time.Duration`, P-472): the compiler hashes a value as that type.
 * - [value]: the value of a constant of such an integer, string or bool type as Go writes it (`1` of `time.January`, P-540): two constants of one value are one key of a map literal.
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
    val params: String = "",
    val returns: String = "",
    val typeParams: String = "",
    val pkgName: String = "",
    val nonNull: String = "",
    val underlying: String = "",
    val value: String = "",
)

/**
 * The Go named type behind a plain Kotlin type that a binding stub writes as a typealias (`typealias H = @GoNamedType("gin", ...) Map<String, Any?>`, ADR-0013): a
 * value of the alias that meets a Go parameter of another type (an `any`) is converted to the named type (`gin.H(m)`), so that the Go side methods (`MarshalXML`,
 * `MarshalJSON`) are found (Q186, ADR-0018). The IR keeps no typealias abbreviation, a type annotation is what survives. User code does not write it.
 */
@Target(AnnotationTarget.TYPE)
public annotation class GoNamedType(val name: String, val pkg: String, val pkgName: String = "")
