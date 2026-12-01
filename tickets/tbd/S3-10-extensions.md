# S3-10 · Extension functions & properties

| Field | Value |
|---|---|
| Stage / WP | S3.10 (plan) |
| Depends on | S3-01 |
| Route | drone |
| Spec | docs/spec/04-type-system.md#constraints |

## Goal
Compile extension functions and properties to package funcs taking the receiver as first parameter.

## Scope
- in: `fun String.shout()` -> `func String_shout(s string) string` (unexported) / exported per D22 (naming from plan 3.2: `<Receiver>_<name>`); extension properties (getter func, no backing field); nullable receiver; extension on generic receiver deferred to S3-13 (non-generic here); member-wins resolution handled by the frontend; extension in class scope (dispatch + extension receiver).
- out: `@GoName` override and public-overload requirement (S1-10 naming; export S6); Go-type receivers from bindings (S5-04).

## Deliverables
- `tests/golden/extensions.kt` + `.out` + `.go` (new) – on String, Int, user class, nullable receiver, extension property, member-extension
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/ExtensionLowering.kt` (new) – likely already simple: IR has extension receiver as parameter; verify naming and calls
- `docs/dialect.md` – "Extensions"

## Acceptance criteria
- [ ] `fun String.shout() = uppercase() + "!"`; `"a".shout()` emits `String_shout("a")`
- [ ] extension property `val String.firstChar get() = this[0]` call site is a func call
- [ ] nullable receiver `fun String?.orEmpty2()` works with nil `*string`
- [ ] same-named extensions on different receiver types do not clash (mangling)
- [ ] extension on interface type dispatches dynamically on the receiver
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Extension on a Go primitive receiver is a plain function, no struct copy issues; on a class it takes `*T`.
- Overload collision with S1-10 mangling: receiver type is part of the mangled name.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
