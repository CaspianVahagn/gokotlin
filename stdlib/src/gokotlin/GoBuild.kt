package gokotlin

/**
 * A Go build constraint on the Go file generated from this Kotlin file (P-126, ADR-0042): `@file:GoBuild("cgo && sqlite_cgo")` writes `//go:build cgo && sqlite_cgo`
 * before the package clause, so `go build` takes the file only when the constraint holds (platform, `cgo`, a custom tag given to `go build -tags`).
 * [expr] is a Go constraint expression: tags, `!`, `&&`, `||`, parentheses. Two files may declare the same top-level name when their constraints exclude each other
 * (`cgo` and `!cgo`, `linux` and `windows`); the compiler then compiles each combination of the tags separately and writes every file. At most one per file.
 */
@Target(AnnotationTarget.FILE)
public annotation class GoBuild(val expr: String)
