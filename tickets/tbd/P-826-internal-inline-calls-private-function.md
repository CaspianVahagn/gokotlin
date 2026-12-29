# P-826 · An `internal inline` function that calls a `private` function is an internal error in another package

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 or later |
| Depends on | P-819 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
```kotlin
// a/A.kt
package a
private fun make(): Int = 5
internal inline fun v(f: () -> Unit) { println(make()); f() }
// Main.kt
import a.*
fun main() { v { println("x") } }
```
JVM 2.5.0 prints `5`, `x`. Ours: `internal error: the compiler generated Go that does not type-check ... name make_ not exported by package a`.

## Scope
- in: `private` functions, properties and members that the body of an `internal inline` function uses, called from another package: works, or a clear error at the `.kt` line of the call
- out: `private` types in such a body, an error since P-819

## Acceptance criteria
- [ ] Golden with two packages, same output as the JVM or the error
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-819 (2026-12-29); old, also in 0.22.0-alpha.

## Completion note
