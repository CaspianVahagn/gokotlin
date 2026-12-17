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
