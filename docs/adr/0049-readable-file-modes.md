# 0049 · File modes: `"600".toInt(8)` folds to `0o600`, and a `FileMode` constant prints in octal

## Status

Accepted

## Date

2026-12-10

## Context

P-181 (genki finding GK-045). Go writes file modes in octal (`os.WriteFile(p, b, 0o600)`, `os.Chmod(p, 0o755)`). Kotlin has no octal literal, so a Go file mode had to be written in decimal or binary (`FileMode(384)`, `FileMode(0b110100100)`), and the generated Go repeated the decimal: `os.Chmod(path, fs.FileMode(384))`. Neither side reads as the mode.

A `0o600` literal in the source would need a change of the Kotlin lexer and parser. The frontend is the unmodified Kotlin compiler (ADR-0001, `kotlin-compiler-embeddable`); a fork for one literal form is out of proportion, and the IDE would still mark it as an error.

## Decision

1. **The source form is standard Kotlin: `"600".toInt(8)`.** The stdlib gets `String.toInt(radix: Int): Int` (Kotlin's own signature; until now only `toIntOrNull(radix)` existed). At run time it is `strutil.AtoiRadix(s, radix)`: a leading `+` / `-` is allowed, bad digits throw Kotlin's `NumberFormatException`, a radix outside 2..36 an `IllegalArgumentException`, as on the JVM.
2. **Two literals fold to a Go constant in the same base.** `"<digits>".toInt(<radix>)` whose receiver and radix are literals, with a radix that Go can write (2, 8, 10, 16), ASCII digits of that radix only (no sign, no `_`) and a value that a Kotlin `Int` literal can have (at most 2^31-1), is the untyped Go constant `0o600` / `0xff` / `0b101` / `42` (leading zeros dropped, zero is `0`). The bound keeps the constant within what the backend already writes for `Int` literals: a larger untyped constant could overflow a Go constant expression (`"7fffffffffffffff".toInt(16) + 1` is a compile error in Go, while the run-time call wraps like any `Int`, D1). Anything else stays the run-time call, so the behaviour is the same either way; the fold only changes how the constant is written. `FileMode("600".toInt(8))` is `fs.FileMode(0o600)`.
3. **A constant of `fs.FileMode` prints in octal.** The Go conversion of P-64 (`FileMode(n)`) whose argument is an integer literal from 1 to `0o777` prints the literal in octal: `FileMode(384)` and `FileMode(0b110_000_000)` are `fs.FileMode(0o600)` too. Larger values (the type bits `ModeDir`, `ModeSetuid`, ...) and 0 keep their decimal form. Only `io/fs.FileMode` (and so `os.FileMode`, an alias of it) gets this: it is the one Go integer type whose values Go code writes in octal by convention.

No new name enters the dialect: `toInt(radix)` is Kotlin's, and the fold and the octal printing change only the text of the generated Go.

## Consequences

- `os.chmod(path, FileMode("600".toInt(8)))` reads as the mode on both sides; golden `file_mode_octal` pins the forms (`chmod`, `writeFile`, `mkdirAll`, the fold in other bases, the run-time call for a non-literal and a bad literal).
- Existing programs with `FileMode(420)` get `fs.FileMode(0o644)` in their Go output (goldens `go_named_int`, `go_named_int_ops` updated); behaviour is unchanged.
- Documented in `docs/dialect.md` (named Go integer types, P-64 bullet) and the docs site interop page on Go types.

## Alternatives rejected

- **A `0o600` literal.** Needs a fork of the Kotlin lexer / parser and of the IDE plugin (ADR-0001).
- **A new helper (`octal("600")`, `fileMode("0600")`, `perm { owner(rw) }`).** A gokotlin-only name in package `kotlin` (or a library) for what Kotlin already spells `"600".toInt(8)`; `fileMode` would tie the stdlib to a Go binding type; a permission DSL is more API than the problem needs.
- **Binary literals only (`0b110_000_000`), documented.** Readable as `rw- --- ---` with `_` groups of three, and it prints in octal with decision 3, but the octal digits are what Go users know and copy from Go code. It keeps working.
- **Print every constant of every named integer type in octal or hex.** Durations, signals and counters are decimal in Go code.
