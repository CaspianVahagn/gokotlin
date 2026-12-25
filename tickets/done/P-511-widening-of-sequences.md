# P-511 · `Sequence<Int>` as a `Sequence<Any>`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | P-508 |
| Route | scout |
| Spec | ADR-0023, amendments; ADR-0021 |

## Goal
A `Sequence` of narrower elements can be given where a `Sequence` of a wider type is expected.

## Scope
- in: a lazy adapter (`func(yield func(any) bool) { s(func(x int) bool { return yield(x) }) }`) at arguments, results, properties and assignments; the source is evaluated once (P-508 is that bug for function values); early stop
- in: elements that cannot be converted are a diagnostic, as for a `List`; no `rt.Widen` and no reflection where the types are known

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, with an infinite source and `take`
- [x] `guide/sequences.mdx` and `docs/dialect.md` brought up to date
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-25. `IrToGo.sequenceAdapter`: a lazy converting `iter.Seq` at arguments, results, properties, assignments, tuple components and function results; the source is evaluated once; null stays null; unconvertible elements are diagnostics. ADR-0023 already has the amendment. Goldens `sequences_widened` (output of JVM Kotlin, infinite source with `take`) and `sequences_widened_unsupported`; `guide/sequences.mdx` and dialect.md updated.

Verification: `./gradlew goldenTest` (875 pass, 4 header goldens then updated for `quiet=` and re-run); `:compiler:backend:test :compiler:driver:test :compiler:frontend-bridge:checkStdlib launcherCheck` pass; `rt` gofmt, go vet, go test pass.
