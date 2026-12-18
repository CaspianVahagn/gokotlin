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
- [x] golden as above, `go vet` clean, output equal to Kotlin semantics.
- [x] Q886 moved to `docs/close_questions.md`, CHANGELOG `### Fixed` entry.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Reproduced by the P-384 major with a scratch case (deleted). It fails at build time (`go vet` "impossible type assertion"), so it isn't silently wrong, but every unsupported or edge shape must still compile or give a `GoktDiagnostic`.

## Completion note (2026-12-18)
- Summary: `InterfaceSites.assertable(operand, target, sets)` says whether `go vet` accepts `x.(T)` between the Go types of two Kotlin types: always when either side is no Go interface with methods (`any`, a class, a primitive, a type parameter); between two interfaces when one extends the other non-generic one, or when `GoMethodSets.compatible` accepts the pair (the P-384 check, reused). IrToGo's `vetOperand` asserts on `any(x)` where it does not: the narrowing `if` (`guarded`, `guardedElse`: `if _t1, _t2 := any(s).(Counted); _t2 {`), the smart cast (`any(s).(Counted)`), and the type switch, whose subject is `any(s)` when any case is refused (`switch _t1 := any(s).(type)`: the binding is a temporary, since named like the subject it would be an `any` in the branches that read the subject unnarrowed). An operand that is already `rt.Unview` / `rt.Unbytes` (an `any`) is left as it is. The site forms (P-377 / P-384) were already guarded by `goAssertable`.
- Not folded to a constant `false` (Q886's alternative): a conflict of Go names (mangling, `@GoName`, stubs, a generic interface that `GoMethodSets` cannot decide) does not prove the Kotlin answer; the run-time test gives Go's, which is false exactly when no Go type implements both. The golden shows a refused-but-true pair (`Source<Int>` / `Getter`, both `Get() int`).
- Deviations: none.
- Findings: none new.
- Verification: `./gradlew goldenTest -Pcase=cast_narrowing_conflicting_interfaces` PASS (vet clean, stdout = hand-written Kotlin semantics); the 212 golden/debug cases whose `.go` has a type assertion or type switch (incl. `cast_interface_site`, `cast_interface_site_order`, `cast_interface_site_unrelated`, `smart_cast_type_assertion`, `smart_cast_property_subject`, `go_iface_to_go_class_cast`) run in one runner invocation without `-PupdateGolden`: 212 passed, no `.go` changed; `./gradlew :compiler:backend:test` green. Full gate by the sentinel.
