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
- [ ] Goldens with the output of JVM Kotlin for what is fixed
- [ ] Definition of Done (CLAUDE.md) satisfied
