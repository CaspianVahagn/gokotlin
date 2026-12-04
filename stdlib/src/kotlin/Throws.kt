package kotlin

import kotlin.reflect.KClass

/**
 * Export to Go (P-39, ADR-0030 #5): a Go consumer calls a `@Throws` function as `v, err := ParseUser(s)`. The exported Go name is the wrapper `func ParseUser(s string) (int, error)`
 * (a `Unit` function returns just `error`); it runs the unexported panicking body `parseUser` under `rt.Try` and returns the exception itself as the `error`. Kotlin code of the same
 * Go package calls the body, Kotlin code of another package calls the wrapper and throws the same exception again. [exceptionClasses] is documentation only.
 *
 * Allowed on a public top-level function and on a public method of a final class; not on a member of an interface or an open / abstract class, not on an override, a generic or
 * `suspend` function: those are compile errors. A function without `@Throws` keeps panicking with its exception.
 */
@Target(AnnotationTarget.FUNCTION)
public annotation class Throws(vararg val exceptionClasses: KClass<out Throwable>)
