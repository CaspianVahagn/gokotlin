# P-386 · Narrowing `is` / smart cast / type switch between interfaces with conflicting Go methods (Q886)

| Field | Value |
|---|---|
| Stage / WP | post-POC (bug fix, found in P-384) |
| Depends on | P-384 |
| Route | major (IrToGo narrowing forms) |
| Spec | Q886 in `docs/open-questions.md`; `tickets/done/P-384-cast-unrelated-interfaces-site.md` (`GoMethodSets`, `InterfaceSites.goAssertable`) |

## Goal
A narrowing test between two interfaces whose Go method sets conflict (`Size() int` / `Size() int64`) produces Go that compiles: `if (s is Counted)` of a stable value, the smart cast after it, and `when (s) { is Counted -> }`.

## Scope
- in: the S3-08 / P-370 `guarded` narrowing `if`, the smart cast `x.(I)` after it, the type switch `case I:`; when `GoMethodSets.compatible` refuses the pair, go through `any` (`any(x).(I)`, `case I:` on `any(x)`) or keep the rt helpers. Pick whichever reads better and still passes `go vet`.
- out: Q887 (a hoisted cast in a returned `if`'s condition, performance only).

## Deliverables
- golden `cast_narrowing_conflicting_interfaces` (`.kt`, `.go`, `.out`): narrowing `if`, smart cast, `when` type switch for a conflicting pair; the compatible pair keeps the site form.

## Acceptance criteria
- [ ] golden as above, `go vet` clean, output equal to Kotlin semantics.
- [ ] Q886 moved to `docs/close_questions.md`, CHANGELOG `### Fixed` entry.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Reproduced by the P-384 major with a scratch case (deleted). It fails at build time (`go vet` "impossible type assertion"), so it isn't silently wrong, but every unsupported or edge shape must still compile or give a `GoktDiagnostic`.
