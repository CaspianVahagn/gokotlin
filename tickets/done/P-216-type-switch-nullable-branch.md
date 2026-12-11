# P-216 · A `when` branch `is Sq?` of a type switch does not match null (found in P-212)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found in P-212, Q562) |
| Depends on | — |
| Route | major |
| Spec | `IrToGo.typeSwitchStmt`, docs/dialect.md (when with `is`) |

## Goal
A `when (s) { ...; is Sq? -> ... }` branch is taken for a null subject, as in Kotlin.

## Scope
- in: `fun f(s: Shape?): String = when (s) { is Circle -> "circle"; is Sq? -> "sq or null ${s?.side}"; else -> "other" }` is
  `switch s := s.(type) { case *Circle: ...; case *Sq: ...; default: ... }`: `f(null)` prints `other` (Go's `default`), Kotlin prints `sq or null null` (verified
  2026-12-11). A nullable `is T?` branch needs `nil` among its cases (`case *Sq, nil:`); with two types the Go binding has the subject's type, so the branch must not
  narrow through the binding (its reads are the smart cast `rt.AsOrNilCast[*Sq](s, "Sq")` of P-212). Also `!is T?`, and the subject forms of `switchOperand`.
- out: the implicit cast itself (P-212)

## Deliverables
- `compiler/backend` (`typeSwitchStmt`); golden case (output)

## Acceptance criteria
- [x] the form above prints Kotlin's result for null, `Sq` and `Circle` subjects
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `compiler/backend/.../IrToGo.kt` `typeSwitchStmt`: a branch `is T?` tests `T` (the type made not null: `is Int?` is `case int`, was the box `*int`) and
  lists `nil` (`case *Sq, nil:`); `is Nothing?` is `case nil:` (was `unsupported: type kotlin.Nothing?`). A case with `nil` does not narrow (Go gives the binding the
  subject's type there), so the reads of the subject are the smart cast of P-212 (`rt.AsOrNilCast[*Sq](s, "Sq")`). Kotlin's first-match order: only the first `is T?`
  lists `nil` (Go allows one `nil` case), a type that an earlier case lists is left out of a later case (Go rejects a duplicate case: `is Sq -> ...; is Sq? -> ...` is
  `case *Sq:` + `case nil:`), a case left with no type is dropped (Kotlin never takes it), and when a case of several types is left with one (Go would type the binding
  as that one) the binding is a temporary instead of the subject's name. Every subject form of `switchOperand` turns null into a nil interface (`rt.IfaceOrNil`,
  `rt.AnyOrNil`, an interface / `Any?` as it is; a type parameter's `any(t)` is a typed nil for a class `T`, Q565), so `nil` matches it.
- Golden changes: new `type_switch_nullable_branch` (the ticket's form; statement position; `is Circle?` before `is Sq?` (Kotlin's smart cast makes it an if chain);
  `is Sq` before `is Sq?`; `is Int?` / `is String?` of an `Any?`; a nullable final class and a box subject with `is Nothing?`; a sealed subject exhaustive through
  `is Leaf?` (no default; as an expression and with a `return` in every branch); a branch reduced to one type; a `when (val x = ...)` subject; a type-parameter subject;
  `!is Sq?` and `null ->` (if chains); null, `Sq`, `Circle`, `Tri` and boxes each; expected output written by hand from Kotlin's semantics). No existing `.go` changed.
- Deviations from ticket/spec (+ ADR link): none. Beyond the named form: `is Int?` / `is Nothing?` branches, and the dedupe of a type an earlier case lists (needed for
  `is Sq -> ...; is Sq? -> ...`, which would be a duplicate Go case).
- Findings / open questions added to docs/open-questions.md: Q562 resolved; Q565 (a type test / type switch of a type-parameter operand sees a typed nil pointer
  and a box as their Go types, silently wrong, new ticket P-218); Q566 (`is Nothing?` outside a type switch and an exhaustive non-sealed `when` with
  `is Nothing?` are reported; drop, documented).
- Verification (targeted only, owner rule): `./gradlew goldenTest -Pcase=type_switch_nullable_branch`: PASS (gofmt, vet, output); neighbours one by one, 89 cases, all PASS, no `.go` changed: every golden whose `.go` has a `switch ... .(type)` (81, incl. `sealed`, `nested_sealed`, `generics_sealed`, `data_object_sealed`, `sealed_open`, `expr_when`, `template_var_switch_edges`, `nullable_smart_cast_final_class`, `casts`, `smart_casts_p13`, catch clauses) plus `when_basic`, `when_subjectless`, `sealed_missing`, `readable_val_if_when`, `nullability` and the debug case `debugger_tour`; `./gradlew :compiler:backend:test --rerun` PASS. Launcher: `gokt/` has no `when` type switch (only catch switches on `rt.ToThrowable`) and `launcher/` no `is T?` branch, so its Go is unchanged (launcherSync not run). Full gate, e2e and docs site not run / not edited (brief: the docs-site edits are in the report).
