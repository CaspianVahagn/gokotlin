# S3-14 · `value class`

| Field | Value |
|---|---|
| Stage / WP | S3.14 (plan) |
| Depends on | S3-01 |
| Route | drone |
| Spec | docs/spec/04-type-system.md#type-mapping-decision |

## Goal
Compile `@JvmInline value class`-style single-property value classes to named Go types.

## Scope
- in: `value class UserId(val raw: String)` -> `type UserId string`; members as value-receiver methods; `init` validation in constructor func; interface implementation (boxing = Go interface holding the named type); `toString`, `equals` (Go `==`); use as map key; nullable `UserId?` -> `*UserId`.
- in: reuse `InlineClassDeclarationLowering` from backend.common as a base (mangling of functions taking value classes is not needed: Go named types are distinct).
- out: multi-field value classes (unsupported diagnostic); generic value class (S3-13 follow-up); export concerns (S6).

## Deliverables
- `tests/golden/value_class.kt` + `.out` + `.go` (new) – wrapper with validation, method, interface impl, map key
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/ValueClassLowering.kt` (new)
- `docs/dialect.md` – "Value classes"

## Acceptance criteria
- [ ] `value class UserId(val raw: String)` emits `type UserId string` and `func (u UserId) Raw() string`
- [ ] constructor with `init { require(...) }` -> `NewUserId(raw string) UserId` containing validation
- [ ] `f(UserId("a"))` and `f("a")` are distinct overloads/types (compile-time)
- [ ] `Map<UserId, Int>` keyed by value class behaves by value
- [ ] value class implementing an interface passes as interface value
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Value classes are Go values: no pointer receivers, no `self` field, cannot be open (frontend).
- `require` in init needs S4/S2-09; until available use an explicit `throw`-free case in the first golden and add the failing case after S4-02.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
