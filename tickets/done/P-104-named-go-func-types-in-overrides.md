# P-104 · Methods that implement a Go interface keep the defined Go func types (`tea.Cmd`), and Go func results with a nilable named type

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by the P-102 spike (Q445, Q448); no longer blocks P-102a (huh path), dependency of P-109 |
| Depends on | S5-08 (Kotlin classes implementing Go interfaces), ADR-0013 / ADR-0018 (`@GoNamedType`) |
| Route | scout |
| Spec | ADR-0009, ADR-0013, ADR-0018, `docs/dialect.md` (Calling Go, implementing Go interfaces) |

## Goal
A Kotlin class that implements `tea.Model` (`init(): Cmd`, `update(msg): Pair<Model?, Cmd>`) generates `func (a *App) Init() tea.Cmd` and `Update(msg tea.Msg) (tea.Model, tea.Cmd)`, so it satisfies the interface.

## Scope
- in: the Go signature of an override of an interface method is the interface method's Go signature (named func / map / slice types written as the named type, also inside `rt.Pair[...]` / `rt.WidenPair` type arguments); `Cmd` stays `() -> Msg` in Kotlin; decide nullability of a `@GoNamedType` func alias (`Cmd?` for nil, so `null` is writable and `::quit` fits) and of Go func results that a library never returns nil (`quit(): Msg?`); golden with a Go interface from a small local module (a method returning a defined func type)
- out: the call-site conversions (Q186, Q201, done)

## Acceptance criteria
- [ ] golden: a class implementing a Go interface with a defined func type in a method signature; `go vet` clean
- [ ] `val c: Cmd = ::quit` and `Pair(this, null)` (or the decision recorded) compile for `tea.Cmd`; the P-102 spike's `App` builds without the hand patch for `Cmd`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Q445 and Q448 hold the evidence and the error messages.

## Re-evaluation on the huh path (P-102 rework, ADR-0040)
The huh path implements `huh.Theme` (an interface method with plain types) and never overrides a method with `tea.Cmd`; not needed by P-109. Standalone; dependency of P-109.

## Completion note
- Date: 2026-12-07
- Summary: a member that overrides a Go interface method whose Go types name a defined func / map / slice type (`@GoNamedType` on the stub's Kotlin type) is no longer "direct": it gets the wrapper, whose Go signature uses the named type (`func (a *App) Init() tea.Cmd`, `Update(msg *tui.Msg) (tui.Program, tui.Cmd)`; `GoImplements.stubFunction` / `namedType` / `hasNamedType`, `isDirect(f, stub)` used by `GoNames`, `ClassCodegen`, and `GoInterfaces.wrapper`). The member keeps the Kotlin types (`init_`, `update`); the wrapper's `return` assigns the func to the named type. Nil side (Q448): the stubs already write `Cmd?` for interface results and `Pair` members, so `null` is the nil command and a lambda the command; the mismatch of `quit(): Msg?` against `() -> Msg` stays and is documented (`{ quit()!! }`). Test: e2e `go_package_names` (a `Program` interface with `Init() Cmd`, `Update(*Msg) (Program, Cmd)`; a lambda command, `::`-less `{ quit()!! }`, a `null` result in a direct and a pair position; Go drives them through the interface).
- Deviations from ticket/spec (+ ADR link): no golden (a golden cannot import a local module and std has no such interface); the e2e project is the test. The `::quit` case from the ticket is not made to compile (decision recorded in Q448).
- Findings / open questions added to docs/open-questions.md: Q445 resolved, Q448 decided.
- Verification: `./gradlew :cli:installDist`; `e2eTest -Pcase=go_package_names`; `./gradlew check` (incl. 320 golden/debug cases and `launcherCheck`, `gokt/` unchanged); `./gradlew e2eTest` (13 passed); spike `tui` regenerated: `go vet` clean and `go build` ok without the `Cmd` patch.
