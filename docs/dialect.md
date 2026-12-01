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

Implemented so far: primitives and operators (S1-01) and `if`/`when`/blocks as expressions (S1-02). The rest of S1 (S1-03 ..) is still open, see [tickets/README.md](../tickets/README.md).

### Numbers and characters (S1-01)

| Kotlin | Go | Notes |
|---|---|---|
| `Byte` / `Short` / `Int` / `Long` | `int8` / `int16` / `int` / `int64` | `Int` is 64-bit (D1) |
| `Float` / `Double` | `float32` / `float64` | |
| `Char` | `rune` | `c.code` is `int(c)`, `'a' + 1` and `c - 'a'` are rune arithmetic, `n.toChar()` is `rune(n)` |
| `UByte` .. `ULong` | `uint8` .. `uint64` | type mapping only; the unsigned classes are not in the stdlib yet |

- **`Int` arithmetic is 64-bit and wraps at 2^63**, not 2^31: `val big = 2147483647; big + 1` is `2147483648`, and `Long.toInt()` is lossless (`int(x)`). Code that relies on 32-bit overflow behaves differently from the JVM. `const val` expressions are still folded by the frontend with 32-bit semantics until S0-09a/S0-09b (see `tests/golden/int64_semantics.kt`).
- Division and remainder truncate toward zero, identical to Kotlin (`7 / 2 == 3`, `-7 % 3 == -1`). `Double % Double` is `math.Mod`.
- Mixed-width operands keep Kotlin's promotion rules (`Byte + Byte` is `Int`, `Int + Long` is `Long`, `Int + Double` is `Double`); the narrower operand is converted explicitly, so `a.toLong() * 2` prints as `int64(a) * 2`.
- `shl`, `shr`, `and`, `or`, `xor`, `inv` are `<<`, `>>`, `&`, `|`, `^`, `^x`; `ushr` is `int(uint(x) >> n)` (`int64(uint64(x) >> n)` for `Long`), so it shifts in zeros across the full 64 bits. **Difference:** Kotlin masks the shift count to the type width; Go does not, so a count at or above 64 gives 0 and a negative count panics.
- `i++`, `i--`, `i += n`, ... print as `i++`, `i += n` when the result is unused; Boolean `and` / `or` become `&&` / `||` only when the right operand has no effect (otherwise compile error "unsupported"), `xor` is `!=`.
- Constant conversions (`300.toByte()`, `3.9.toInt()`) are computed by the compiler with Kotlin semantics (`int8(44)`, `int(3)`).
- **Differences from Kotlin:** Go constant expressions do not wrap (`9223372036854775807L + 1L` is a Go compile error, a non-constant one wraps); `Float`/`Double` print through `fmt` (`5` instead of `5.0`); a `Char` cannot yet be passed where `Any?` is expected (reported as unsupported).

### `if`, `when` and blocks as expressions (S1-02)

Go has no expression `if`, so a value-producing `if`/`when`/block is lowered to statements before the statement that uses it, with a temporary `_t<n>` (numbered per function, top to bottom):

```go
var _t1 string
if x > 0 {
	_t1 = "pos"
} else {
	_t1 = "neg"
}
s := _t1
```

- Evaluation order is Kotlin's: operands to the left of a hoisted `if` that could change are evaluated into temporaries first (`g(a(), if (c) b() else d())` calls `a` first); `else if` chains share one temporary; a condition that needs statements of its own is evaluated only when the earlier ones failed.
- `return` / `throw` branches assign nothing; an `if`/`when` used as a statement allocates no temporary; `while (cond)` with a condition that needs statements becomes `for { ...; if !cond { break }; body }`.
- `try` as an expression (S4-02) and `?:` / `?.` (S3-09) are not supported yet.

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
