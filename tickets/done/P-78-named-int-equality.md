# P-78 · `==` / `!=` on named Go integer types

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; follow-up of P-74) |
| Depends on | P-74 |
| Route | drone |
| Spec | docs/dialect.md (Calling Go); docs/adr/0009-go-binding-stubs.md (amendments P-64, P-74) |

## Goal
`mode.perm() == FileMode(493)`, `d != Second` compile to the Go `==` / `!=` (Q401) instead of `unsupported: operator EQEQ on go.io.fs.FileMode`.

## Scope
- in: the `EQEQ` codegen for values of a named Go integer type (both operands the same stub class, or a stub value and a `null` when nullable); `when (d) { Second -> ... }` if it goes the same way
- out: equality between two different named types (a Kotlin error anyway)

## Acceptance criteria
- [ ] golden `go_named_int_ops` (or a new `go_named_int_eq`) shows `a == b` / `a != b` in the Go and runs
- [ ] the launcher test `init writes gradlew with mode 0755` compares the `FileMode` directly (launcher/src/test/kotlin/InitCleanTest.kt), `launcherSync` + `launcherCheck` green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found by P-73 (Q401).

## Completion note
- Date: 2026-12-04
- Summary: `IrToGo.operator` emits Go `==` / `!=` for two non-null values of the same named Go integer stub class (`namedGoInteger`: a stub class with a `convert` constructor); `when (d) { Second -> }` lowers to the same and works. Golden `go_named_int_ops` extended (`==`, `!=`, FileMode, `when`). Launcher test `init writes gradlew with mode 0755` compares `info.mode().perm() == FileMode(493)`; `launcherSync` run, `launcherCheck` part of check.
- Deviations from ticket/spec (+ ADR link): nullable named integers are not covered (they were not before either).
- Findings / open questions added to docs/open-questions.md: Q401 resolved.
- Verification: `mise exec -- ./gradlew check` (build, goldenTest, launcherCheck, interopTest) green; `(cd bind && gofmt -l . && go vet ./... && go test ./...)` green; `./gradlew ideStubs` run.
