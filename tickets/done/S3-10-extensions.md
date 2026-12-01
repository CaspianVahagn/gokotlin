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
- Date: 2026-12-01
- Summary: an extension function is a package-level Go function with the receiver as its first parameter, named `<Receiver>_<name>` through `GoNaming.collectEntries` (the receiver's type is in the name, so same-named extensions on different receivers do not clash; overloads mangle by the parameters, receiver included). The receiver's Go parameter is named after its type (`GoNaming.nameLocals`, `receiverName`). `IrToGo.function`, `signature` and `callArgs` take the receiver as the first parameter; `IrToGo.property` emits the getter and setter of an extension property as functions (no backing field). A member extension of a final class is a method whose first parameter is the receiver (`ClassCodegen.member` / `method` / `call`, `nameMembers` mangles by it). Goldens: `extensions` (String, Int, user class, interface receiver, nullable receiver, extension property get and set, same-named `describe` on three receivers, member extension).
- Deviations from ticket/spec (+ ADR link):
  - Acceptance `val String.firstChar get() = this[0]`: not writable, `s[i]` on a `String` is typed `Byte` by the stdlib stub (Q104). The golden uses `val String.doubled get() = this + this` instead; the call is still a func call (`String_getDoubled("kt")`).
  - Deliverable `compiler/backend/.../lower/ExtensionLowering.kt` was not created: the IR already has the receiver as a parameter, so no lowering was needed.
  - Member extensions of an open class, an interface or an enum, and extension properties declared in a class, stay `unsupported` with their position (`ClassCodegen.supported`, `ClassCodegen` member properties). They are in the new ticket S3-18.
  - Naming: the receiver's Go parameter is the initial of its type (`s`, `i`, `c`), not the Kotlin name; the nullable receiver is `StringOrNull_orEmpty2`, the existing S1-10 type-name rule.
  - The accessor functions of an extension property have no `//line` on the declaration line (only on the statements), the same as the existing top-level accessors (`GetDoubled`).
- Findings / open questions added to docs/open-questions.md: Q104 (`String.get` typed `Byte`, blocks `this[0]`). New ticket: S3-18.
- Verification:
  - `mise exec -- ./gradlew check :stdlib:checkStdlib` → BUILD SUCCESSFUL, 80 passed, 0 failed (75 baseline + casts, casts_cce, casts_unsupported, inline_reified, extensions); driver unit tests pass (LineCoverageTest includes the new goldens).
  - gofmt and go vet run by the golden runner for each case: pass.
  - `(cd rt && gofmt -l . && go vet ./... && go test ./...)` → pass.
