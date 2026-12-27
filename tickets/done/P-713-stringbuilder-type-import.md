# P-713 · Go that does not compile: a file that names `StringBuilder` only as a type does not import `strings`

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
The program compiles.

## Evidence
Found by P-701, 2026-12-27: `class H { val b: StringBuilder = mk() }`, `fun mk() = StringBuilder("ab")`, `fun main() { println(H().b) }` gives `undefined: strings`: `*strings.Builder` is written as a field and a result type, but nothing in the file calls a function of the package. `IrToGo.goType` registers `rt` only.

## Scope
- in: every Go type of the standard library that `goType` writes (`strings.Builder`, `time.Duration`, ...)

## Acceptance criteria
- [x] Goldens with the output of JVM Kotlin for what is fixed
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `TypeMapper.goPackage` gives the name of the Go package of a mapped type and registers its import; `strings.Builder`, `sync.Mutex` and `sync.WaitGroup` were written with a fixed name and go through it now, with `context` and `rt/regex`, which already did.
- Checked: every type of the stdlib that is mapped to a Go type, each as field, parameter, result, function type, type argument, vararg, receiver, in sealed and generic classes, each in a file of its own: only these three had no import.
- Deviations: none.
- Findings: none.
- Verification: goldens `type_only_imports` (output of JVM Kotlin, also names of the program that are package names) and `type_only_imports_go` (`WaitGroup`, which the JVM does not have); no other golden of the 74 that use these types changes.
