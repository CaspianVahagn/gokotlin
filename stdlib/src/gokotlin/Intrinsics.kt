package gokotlin.internal

/**
 * Marks a bodyless stdlib function that the backend maps directly to a Go function, e.g. `@GoBuiltin("fmt.Println")`.
 * Temporary marker (S0-03); S2-06 generalises it into `@GoIntrinsic`.
 */
@Target(AnnotationTarget.FUNCTION)
public annotation class GoBuiltin(val go: String)
