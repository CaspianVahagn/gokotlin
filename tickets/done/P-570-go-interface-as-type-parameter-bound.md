# P-570 · A Go interface as the bound of a type parameter

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | P-540 |
| Route | scout |
| Spec | docs/spec/04 (interop), ADR-0021 |

## Goal
`fun <T : go.io.Reader> first(t: T)` compiles to `func First[T io.Reader](t T)`.

## Evidence (found by P-540; 0.19.0-alpha has it too)
```kotlin
import go.bytes.newBufferString
import go.io.Reader

fun <T : Reader> first(t: T): Int { val b = ByteArray(1); t.read(b); return b[0].toInt() }
fun main() { println(first(newBufferString("a"))) }
```
The Go is `func First[T any](t T) int` and its body calls `t.Read`, so the Go type check fails. The compiler reports nothing itself.

## Scope
- in: a non-generic Go interface as bound of a function, a class and an extension; several bounds (`where T : Reader, T : Closer`) as an embedded constraint; `T : Reader?`
- in: a Go struct as type argument is its pointer (`*bytes.Buffer`), a defined non-struct type the value (`time.Duration` for `T : Stringer`)
- out: a Go interface as a reified type argument (Q709)

## Acceptance criteria
- [x] Goldens for the cases above; a bound that has no Go constraint is a diagnostic with a position, never Go that does not compile
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: an interface of a Go package is the constraint of the Go type parameter (`Generics.constraint`); a bound that is another type parameter has its bounds. A value of a type parameter given to its Go bound is `rt.Widen` where null has to stay null. A Go type that is no interface is a diagnostic at the bound. `x is T` of an inlined reified `T` that is the Go class of `x` is decided at compile time.
- Deviations from ticket/spec (+ ADR link): ADR-0003, one line for the new constraint.
- Findings / open questions added to docs/open-questions.md: none. A generic class that itself implements a Go interface stays a diagnostic (S5-08, P-115).
- Verification: goldens `go_iface_type_bound`, `go_iface_type_bound_packages` (library header), `go_iface_type_bound_unsupported`; existing golden changed: `go_iface_result_twins` (`CloseAll[T any]` is `CloseAll[T io.Closer]`).
- Docs site: not changed in this lane (shared sources in `../gokotlinDocs`); the text for its pages is in the report to the sentinel.
