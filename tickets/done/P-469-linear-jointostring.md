# P-469 · `joinToString` builds its text in linear time

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (collections, sequences) |

## Goal
`joinToString` is `strings.Join` or a `strings.Builder`, not `result += ...`.

## Evidence (0.18.0-alpha)
20 strings: 2225 ns and 38 allocations, `strings.Join` 312 ns and 1. Quadratic in the length of the result, and in all five projects. [smell analysis](../../docs/research/2026-12-generated-go-smells/README.md) A2, details in `realworld.md`.

## Scope
- in: `List`, arrays, `Iterable`, `Sequence`, with and without `transform`
- in: a `List<String>` (not `List<String?>`, not `List<CharSequence>`) without a `transform`: `strings.Join`, with prefix and postfix only where given
- in: otherwise a `strings.Builder`; elements are converted as today
- out: new parameters (`limit`, `truncated`)

## Acceptance criteria
- [x] golden: `List<String>` plain, with prefix / postfix, `List<Int>`, `List<String?>` (prints `null`), a `transform`, a sequence, an array, an empty list, a separator with side effects (evaluated once, in order)
- [x] the Go is not longer than today for the plain case
- [x] `docs/dialect.md`: the "Not yet" paragraph and the two table rows are current
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
`stdlib/src/kotlin/collections/Join.kt`, `Iterables.kt`, `sequences/Sequences.kt`, `Array.kt`. Many goldens change: read the diff.

## Completion note

**2026-12-24.** `List<String>.joinToString(separator, prefix, postfix)` is a new overload over `strings.Join` (`joinStrings`, `Join.kt`); the generic forms of `List` (arrays delegate), `Iterable` and `Sequence` write into a `StringBuilder`, an empty constant prefix / postfix is not written. The fused `joinToString` of a chain (`CollectionChainFusion`, it had the same `result +=`) builds into a `strings.Builder` too. `IrToGo` drops `sb.append("")` of a constant (and the `if` around it), as `s += ""` was dropped, so `joinToString("")` has no empty writes. A `Set` receiver is still not supported (unchanged).

Measured (`go test -bench`, the old loop against the generated code): 20 strings 2734 ns, 38 allocations -> 330 ns, 1; 1000 strings 2.43 ms, 12.5 MB -> 12.3 us, 12 kB; 20 `Int` 3507 ns, 58 -> 1152 ns, 26; 1000 `Int` 2.07 ms -> 50.7 us. The plain case is one line of Go instead of the loop.

Goldens: 61 `.go` files changed besides the 5 of P-468, no `.out`. Checked by grouping all changed lines of the diff by shape (temporaries and literals normalised) and reading the lines that were not the builder loop / `strings.Join` shape: renumbered `_t` temporaries (the loop bound of a `strings.Join` call is gone), `enum_entry_computed_args` (a pair of package variables is two now, the label being an expression). New golden `join_to_string_linear`. `gokt/` synced (`launcherSync`).

Verification: `goldenTest` 747 passed, `launcherCheck` ok.

