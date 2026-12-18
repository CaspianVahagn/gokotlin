# P-382 · Audit: `ByteArray` / `String` stdlib operations lower to Go's `bytes` / `strings` functions (SIMD), not loops

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance) |
| Depends on | — |
| Route | scout |
| Spec | CLAUDE.md conventions ("inline first; `@GoIntrinsic` when a direct Go mapping is clearly better"), `stdlib/` |

## Goal
Every `ByteArray` and `String` search / compare operation that Go's standard library implements in assembly is that call in the generated Go.

## Scope
- in: a table of the stdlib members (`indexOf(Byte)`, `lastIndexOf`, `contains`, `contentEquals`, `startsWith` / `endsWith` on arrays, `count { it == b }`, `indexOfFirst` with an equality predicate, `copyInto`, `fill`, `String.indexOf(Char/String)`, `split`, `trim` ...): what they generate today (golden output or `irDump`), what Go has (`bytes.IndexByte`, `bytes.Equal`, `bytes.HasPrefix`, `bytes.Count`, `copy`, `clear`, `strings.Index` ...). Fix the cheap gaps with `@GoIntrinsic` or an inline body that calls the Go function; ticket the rest.
- out: new API.

## Acceptance criteria
- [ ] the audit table in the completion note (member, generated Go before / after).
- [ ] golden `bytes_stdlib_intrinsics` for every changed member; behaviour unchanged (edge cases: empty arrays, `from` out of range, negative bytes).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
goktmark's `util.indexByte(b, from, c)` wrapper (cost 115, not inlinable; P-368 cause 8) is a port-side instance of the same thing.

## Completion note (2026-12-18)

Audit (generated Go before -> after; a scratch golden compiled each member):

| Member | Before | After | Why |
|---|---|---|---|
| `ByteArray.indexOf(b)` / `lastIndexOf(b)` | not in the stdlib (unresolved reference) | `rt.IndexByte(a, b)` / `rt.LastIndexByte(a, b)` = `bytes.IndexByte` / `LastIndexByte` over the `[]byte` view (no copy) | Kotlin API that was missing; Go has the SIMD form. No `fromIndex` (Kotlin has none): `a.view(from).indexOf(c)` for a start, plus `from` |
| `b in a` / `contains` (ByteArray) | `slices.Contains(a, x)` (element loop) | `rt.IndexByte(a, x) >= 0` | same result; negative bytes compare as `int8` -> `byte` of the same bit pattern |
| `contentEquals` (ByteArray) | `slices.Equal(a, b)` (loop) | `rt.EqualBytes(a, b)` = `bytes.Equal` | nil equals empty in both; lengths differ -> false |
| `count { it == b }`, `indexOfFirst { it == b }` | `for` loops | unchanged | arbitrary predicate; recognising an equality predicate is a new lowering (out of scope), Q891 |
| `copyInto` | `rt.CopyInto` = `copy` (memmove) | unchanged | already the Go builtin |
| `fill(v, from, to)` | `for i := a; i < b; i++ { d[i] = v }` | unchanged | Go has no memset for a non-zero value; the zero value could be the `clear(d[a:b])` idiom, but a range outside the array must then throw Kotlin's exception at the same point (the loop panics at the first bad index); Q892 |
| `startsWith` / `endsWith` / `ignoreCase` on arrays | not Kotlin API | n/a | out of scope (new API) |
| `String.indexOf(Char/String)`, `lastIndexOf`, `contains`, `startsWith`, `endsWith`, `replace`, `split(String)`, `trimStart/End(chars)`, `uppercase`, `lowercase` | `strings.Index(Rune)` / `LastIndex` / `Contains(Rune)` / `HasPrefix` / `HasSuffix` / `ReplaceAll` / `Split` / `TrimLeft/Right` | unchanged | already `strings` calls (byte indexes, D7) |
| `String.indexOf(x, startIndex)`, `startsWith(p, i)`, `trim()`, `split(vararg)` | `strutil.*` | unchanged | Kotlin clamping / `isWhitespace` set / delimiter semantics that `strings.*` lacks (a negative `startIndex` counts as 0, Kotlin whitespace) |
| `String.count { it == c }` | `for range` loop | unchanged | a predicate, as above |
| `ignoreCase` variants | not in the stdlib | n/a | new API |

Files: `stdlib/src/kotlin/Array.kt`, `rt/bytes.go` (`IndexByte`, `LastIndexByte`, `EqualBytes`), `rt/bytes_test.go`, golden `bytes_stdlib_intrinsics` (new, `.out` by hand), `stdlib_primitive_array_ops.go` (one line: `slices.Contains(bs, 104)` -> `rt.IndexByte(bs, 104) >= 0`), `docs/dialect.md` (arrays paragraph), `CHANGELOG.md`.
goktmark: the stdlib now offers `ByteArray.indexOf(c)` / `lastIndexOf(c)`; the port's `util.indexByte(b, from, c)` can become `b.view(from).indexOf(c)` plus `from` (no copy) once it is happy with the view; a direct `indexOf(c, from)` is not Kotlin API and was not added.
Findings: Q891 (equality-predicate `count` / `indexOfFirst` as `bytes.Count` / `IndexByte`), Q892 (`fill` of zero as `clear`).
Verification: `goldenTest -Pcase=bytes_stdlib_intrinsics` pass; full `goldenTest` before the golden update: only `stdlib_primitive_array_ops` differed, updated and passes; `:stdlib:checkStdlib` pass; `cd rt && gofmt -l . && go vet ./... && go test .` pass.
