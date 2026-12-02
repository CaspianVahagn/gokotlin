package gokotlin

/**
 * A Go package that the file imports for its side effects only (P-14, ADR-0013): `@file:GoBlankImport("modernc.org/sqlite")` is
 * `import _ "modernc.org/sqlite"` in the Go file generated from this Kotlin file, so that the package `init` runs (a `database/sql` driver registers
 * itself that way). [path] is a Go import path of the standard library or of a module in `go.mod`; the package is not bound (nothing to call).
 */
@Target(AnnotationTarget.FILE)
@Repeatable
public annotation class GoBlankImport(val path: String)
