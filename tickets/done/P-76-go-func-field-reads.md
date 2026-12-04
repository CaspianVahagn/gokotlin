# P-76 · Reading Go function fields with an `error`, `MutableList` fields that Go sees grow

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; follow-up of P-60, P-64, P-65, P-66, P-68) |
| Depends on | P-65 |
| Route | scout |
| Spec | docs/dialect.md (Calling Go); docs/adr/0009-go-binding-stubs.md (amendment of 2026-12-04) |

## Goal
`val f = client.checkRedirect` and a list that stays shared with a Go slice field (Q383).

## Scope
- in: the `fn:` conversion in the read direction (a Go function value wrapped as a Kotlin lambda), a decision for the `MutableList` field aliasing
- out: slice variables at package level

## Acceptance criteria
- [ ] a golden case that reads and calls a Go function field with an `error` result
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found by P-65 (Q383).

## Completion note
- Date: 2026-12-04
- Summary: reading a Go function field with an `fn:` token is the Kotlin lambda of the declared type (`GoCalls.funcReader`, inverse of `funcWrapper`: `rt.ErrorOf` / `rt.Bytes` for the arguments, `rt.WrapError` for the result, nil is `null` for a nullable type). The `error` result is returned as a `GoError?`, not thrown. Golden `go_func_field_reads` (set, read, call, error result, nil field).
- Readability (review): `x.f == null` / `!= null` of a function field is `x.F == nil` (`GoCalls.funcPlace`, used by `IrToGo.operator`), without the wrapper.
- MutableList field decision (Q383): keep copy semantics. `cmd.env = list` stores the slice at that moment, a later `add` is not seen by Go; reading the field is the field's own `MutableList` (pointer), so adds through that read are Go's. A live view would need a write-back on every `add` of a Kotlin variable, which ADR-0004's representation cannot do cheaply. Documented in docs/dialect.md and the ADR-0009 amendment.
- Deviations from ticket/spec (+ ADR link): none.
- Findings / open questions added to docs/open-questions.md: Q383 resolved.
- Verification: `mise exec -- ./gradlew check` (build, goldenTest, launcherCheck, interopTest) green; `(cd bind && gofmt -l . && go vet ./... && go test ./...)` green; `./gradlew ideStubs` run.
