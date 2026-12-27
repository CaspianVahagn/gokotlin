package gokotlin.internal

/**
 * Maps a bodyless stdlib declaration directly onto Go (S2-06). Stdlib-internal, not user API (user-facing Go calls come from
 * the bindings of S5; the generated binding stubs use it for the map / index members of a defined Go map or slice type, P-316). Full reference: `stdlib/README.md#goIntrinsic`.
 *
 * [target] is a Go expression template: `$0`, `$1`, ... are the arguments (the receiver, dispatch or extension, is `$0`),
 * `$R` is the Go result type, `$T0` ... the Go types of the call's type arguments. The target `ctx` alone is the context of the calling suspend function (a value,
 * `goContext()` of P-34), not a call. A target that is only a function name
 * (`"strings.ToUpper"`) is a call with all arguments. The package of a qualified name (`strings.`, or `` `math/rand`.Intn ``
 * for a path with a slash) is imported on use.
 *
 * [into] turns the call into the assignment statement `into = target` (`xs = append(xs, v)`); such a call is only valid as a statement.
 * [statement] marks a target that is a Go call statement without a value (`delete(m, k)`); it too is only valid as a statement.
 * [refTarget] is the template for a call whose result is a nullable class reference or interface (`V?` with `V` a class): that Go type has `nil`
 * itself, while `Int?` / `String?` is a pointer to a box and uses [target] (`m[k]` is `rt.Lookup(m, k)` for the box, `m[k]` for a reference).
 * [unorderedTarget] is the template for a call whose first type argument is a type parameter or a class of the program, which is not a Go `cmp.Ordered` type, or `Double` / `Float`, which Go orders in another way (P-664)
 * (`sorted()`: `slices.Sorted` for `Int`, `rt.Sorted` for a `T : Comparable<T>`, which orders with `rt.Compare`; S3-23).
 * [unitTarget] is the template for a call whose first type argument is `Unit`: a function type with a `Unit` result has no Go result, so a generic Go function
 * `F[T any](f func() T)` cannot take it and rt has a second, non-generic one (`runBlocking { println() }` is `rt.RunBlockingUnit`; P-27).
 * [equalsTarget] is the template for a call on a list or array (`$0`) whose elements do not compare with Go's `==` as Kotlin's `equals` does: a class with an
 * equals (a data class), an interface, `Any`, a type parameter, a nullable element, a `Double` (`contains`: `slices.Contains` for `Int` / `String`,
 * `rt.ListContains` for a data class or a sealed interface; P-176).
 * [scalarTarget] is the template for a call on a list (`$0`) whose elements hold no pointer (numbers, `Boolean`, `Char`, an enum), where [target] does work only for the
 * garbage collector (`clear()`: `$0[:0]` for `Int`, `slices.Delete`, which zeroes the elements, for any other element; P-477).
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.CONSTRUCTOR)
public annotation class GoIntrinsic(val target: String, val into: String = "", val statement: Boolean = false, val refTarget: String = "", val unorderedTarget: String = "", val unitTarget: String = "", val equalsTarget: String = "", val scalarTarget: String = "")
