# P-512 · A null `Chan` given to `Any?` or a type parameter is not null

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-494 |
| Route | scout |
| Spec | docs/dialect.md (channels, nullability); P-462 (`FuncOrNil`) |

## Goal
**Silently wrong** (found by P-494): `val x: Any? = gate()` with `fun gate(): Chan<Unit>? = null` has `x == null` false and prints `<nil>`; `fun <T> show(x: T) { println(x) }` with `show(gate())` prints `<nil>`.

## Scope
- in: a nil channel becomes a nil `any` at every conversion (argument, assignment, result, collection element, vararg, template), as `rt.FuncOrNil` does for functions
- in: check the other stdlib types that are typed nils in Go (`Job?`, `ByteBuilder?`, `Result?`, `Sequence?`) with `== null`, `is`, `?:` and in a `List<Any?>`

## Acceptance criteria
- [x] Golden with every kind above; expected output from the rules of Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-25
- Summary: a nullable `Chan` / `SendChan` / `RecvChan` goes into `any` by `rt.IfaceOrNil[any]`, a nullable `Sequence` / `Flow` by `rt.FuncOrNil` (`IrToGo.isTypedNil` / `nilOrAny`, at the places of P-462); `rt.isNilValue` counts a nil channel as null (type parameter values). `is` / `as` / `as?` to `Any` of a stdlib reference (`TypeMapper.isStdlibReference`) is answered from the static types (before: a diagnostic). `Result?` and `ByteBuilder?` are pointers and were right; `Job?`, `Comparator?` are Go interfaces and were right. Goldens `nil_chan_in_any`, `nil_chan_in_any_sites` (outputs by Kotlin's rules, the JVM has no `Chan`); rt `TestIsNilOfChannel`.
- Deviations from ticket/spec (+ ADR link): none.
- Findings / open questions added to docs/open-questions.md: none (noticed bugs are in the hand-off report)
- Verification: full `goldenTest` 802 passed, 4 golden diffs that are the intended new Go (`comparator_typed_keys`, `stdlib_followups_q1047`, `stdlib_gaps_q610`, `string_indices_trim_predicate`), updated and passing; `:compiler:backend:test`, `:stdlib:checkStdlib`, `launcherCheck` pass; `rt` gofmt, `go vet`, `go test ./...` pass.
