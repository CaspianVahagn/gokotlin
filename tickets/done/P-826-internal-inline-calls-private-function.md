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
- [x] Golden with two packages, same output as the JVM or the error
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-819 (2026-12-29); old, also in 0.22.0-alpha.

## Completion note
2026-12-29. It works; it is no error.

- **Decision.** The private declaration gets an exported accessor in its package (`MakeForInline`), made only where an inlined body in another package needs it. It is listed as `// internal` for `gokt api-dump` and yields its name to every declaration of the source, like the helper of a default argument (P-230). Kotlin/JVM does the same with a synthetic accessor.
- **Rejected: exporting the private name**, as `internal` names are in a project of several packages (`GoNaming.exportsInternal`). A private `close()` would become `Close`, and Go interfaces are structural: `door is Closer` would turn true. A private property would become a field that `encoding/json` writes. It would also change the Go of the declaring package at every use.
- **Rejected: an error.** Kotlin accepts the program, and the pattern (a private constructor or counter behind an inline function) is common.
- `InlineAccessLowering` (new) runs after `DefaultArgsLowering`, when each call has all its arguments and before a pass moves a read. A `private const val` is its value. `@file:GoBuild` selections ask for accessors through `VariantDemand.inlineAccess`.
- Errors at the call, with the way out (both run): a private member through a `Box<*>`; a private property that holds a Go value of a defined non-struct type, of which an accessor would return a copy.
- Kotlin itself refuses a private type (P-819) and a callable reference to a private declaration in such a body.
- A test in another package that needs an accessor adds it to the main file, as P-809 says for the other helpers.
- Goldens: `internal_inline_private_packages`, `internal_inline_private_members_packages` (output of JVM Kotlin 2.5.0, also with `--prod`), `internal_inline_private_unsupported`. Driver tests in `BuildVariantsTest` and `TestSourcesIndependenceTest`.
- Verification: see the note of P-820, the three tickets were verified together.
