package gokotlin

/**
 * **Export to Go** (P-38, ADR-0030 #9): a Go function has no default arguments, so a Kotlin function with defaults is exported with its full signature only:
 * `fun parseUser(s: String, strict: Boolean = false)` is `ParseUser(s string, strict bool)`. `@GoOverloads` adds one variant for every trailing-default prefix, named
 * after the Go name of the function and the number of Go parameters of the variant (an extension receiver counts): `ParseUser1(s string)`. A variant evaluates the
 * default expressions of the omitted parameters like a Kotlin call that leaves them out does (in order, once per call).
 *
 * Allowed on a public top-level function and a public method of a final class (a generic, `suspend` or `inline` function is not supported); on a constructor of a public final class it adds the secondary constructors `NewConfig1` (P-81); on a
 * private or internal function it is a warning. The variants take part in the name checks of export mode: a variant name that another declaration has is an error
 * (`@GoName` on the other declaration is the fix). A `@GoName("Parse")` on the function names the full one (`Parse`) and the variants derive from it (`Parse1`).
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CONSTRUCTOR)
public annotation class GoOverloads
