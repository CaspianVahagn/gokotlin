# gokotlin dialect reference

gokotlin accepts Kotlin syntax and compiles it to Go source. Where Kotlin and Go semantics differ, the Go semantics win and the difference is listed here. The rules below are fixed; changing one requires an ADR (see [docs/adr/README.md](adr/README.md)).

Locked scope and decisions: [docs/spec/00-decisions.md](spec/00-decisions.md).

## Dialect rules (D1–D22)

| # | Kotlin | Go | Notes |
|---|---|---|---|
| D1 | `Int` | `int` | 64-bit on 64-bit targets. Deliberately differs from JVM; avoids conversions at every Go call. **Risk:** frontend constant folding assumes 32-bit (see §5). |
| D2 | `Long` / `Short` / `Byte` | `int64` / `int16` / `int8` | |
| D3 | `UByte` / `UInt` / `ULong` | `byte` / `uint` / `uint64` | |
| D4 | `Float` / `Double` | `float32` / `float64` | |
| D5 | `Boolean` | `bool` | |
| D6 | `Char` | `rune` | |
| D7 | `String` | `string` (UTF-8) | `length` = byte length (`len`). Provide `.runeCount`, `.runes`, `.bytes`. Indexing `s[i]` returns a byte, documented. |
| D8 | `Any` / `Any?` | `any` | |
| D9 | `Unit` | no return value | `struct{}` only where a value is required (generics, lambdas returning Unit). |
| D10 | `Nothing` | function ends with `panic` | |
| D11 | `T?` (reference) | `*T` / interface value, `nil` | |
| D12 | `T?` (primitive) | `*T` | e.g. `Int?` → `*int` |
| D13 | `List<T>` / `MutableList<T>` | `[]T` | Mutability is enforced by the Kotlin type checker only. |
| D14 | `Map<K,V>` / `MutableMap<K,V>` | `map[K]V` | Iteration order is **not** insertion order (Go semantics). Provide `LinkedMap` in stdlib if needed. |
| D15 | `Set<T>` | `map[T]struct{}` | |
| D16 | class | `struct` + pointer receiver; reference = `*T` | |
| D17 | Exceptions | `panic` carrying `*rt.Throwable`; `try` = `defer`/`recover` | Go `error` returns convert at the boundary (S4, S5, S6). |
| D18 | `suspend` / coroutines | blocking functions on goroutines; cancellation via `context.Context` | No continuation-passing (CPS) transform. |
| D19 | Reflection | not supported beyond `::class.simpleName` and `is` checks | |
| D20 | `==` | primitives/strings: `==`; classes: `Equals` method; data classes: generated | `===` → pointer equality |
| D21 | `hashCode` identity semantics | not guaranteed | |
| D22 | Visibility | `public` → Exported (capitalized); `internal`/`private` → unexported | |

## Stage S1 · Core language

Not yet implemented (ticket S1-xx, see [tickets/README.md](../tickets/README.md)).

## Stage S2 · Standard library

Not yet implemented (ticket S2-xx, see [tickets/README.md](../tickets/README.md)).

## Stage S3 · Classes and types

Not yet implemented (ticket S3-xx, see [tickets/README.md](../tickets/README.md)).

## Stage S4 · Exceptions

Not yet implemented (ticket S4-xx, see [tickets/README.md](../tickets/README.md)).

## Stage S5 · Using Go libraries

Not yet implemented (ticket S5-xx, see [tickets/README.md](../tickets/README.md)).

## Unsupported in 0.1.0

The following are out of scope for the 0.1.0 POC and are not planned to work:

- Reflection beyond `::class.simpleName` and `is` checks (D19).
- JVM APIs (`java.*`, `javax.*`, JVM-only standard library parts).
- `kotlinx.*` libraries.
- Sequences.
- Coroutines and `suspend` functions (S7; see D18 for the intended model).
- Exporting Kotlin code as Go packages (S6).
