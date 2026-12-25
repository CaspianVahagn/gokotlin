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
- [ ] Goldens for the cases above; a bound that has no Go constraint is a diagnostic with a position, never Go that does not compile
- [ ] Definition of Done (CLAUDE.md) satisfied
