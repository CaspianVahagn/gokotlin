# P-212 · The smart cast of a nullable interface value to a nullable final class panics on null (found in P-211)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found in P-211, Q559) |
| Depends on | — |
| Route | major |
| Spec | `IrToGo` type operators (`IMPLICIT_CAST`, `operatorTarget`), docs/dialect.md (casts, smart casts) |

## Goal
A value that Kotlin smart casts from a nullable interface to a nullable class (`T?`) is null where the value is null, as in Kotlin.

## Scope
- in: `fun f(s: Shape?): String { if (s !is Sq?) return "other"; return when (s) { is Sq -> "sq"; else -> "null" } }`: the subject is `_t1 := s.(*Sq)`, a plain
  type assertion that panics on a nil `s` (`ClassCastException: interface conversion: main.Shape is nil, not *main.Sq`, verified 2026-12-11); Kotlin returns `"null"`.
  The implicit cast to a nullable target should keep nil (`rt.AsOrNil[*Sq](s)` or a nil check), wherever the smart cast is read (a subject, an argument, a receiver of `?.`).
- out: casts written by the user (`as Sq?`, P-184 family)

## Deliverables
- `compiler/backend` (the implicit cast); golden case (output)

## Acceptance criteria
- [x] the form above prints Kotlin's result for null and non-null values
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `compiler/backend/.../IrToGo.kt` `typeOperator`: an implicit cast (smart cast) to a nullable target whose operand may be null (`arg.type` nullable or a type
  parameter: `keepsNull`) is `rt.AsOrNilCast[*Sq](s, "Sq")`, the cast of `s as Sq?` (nil for nil; any other value passes, as Kotlin checked the type; an unchecked generic
  cast that let another type through is the `ClassCastException` the JVM's checkcast throws, not a silent null), instead of the plain assertion `s.(*Sq)` that panics on a
  nil interface. Every read goes through `typeOperator`, so the `when` subject, an argument, a local, a result, the receiver of `?.`, an elvis operand all keep null. A Go
  struct class target (binding stubs) is `rt.AsStructOrNil` in the same case (was `rt.AsStruct`, the NullPointerException on nil). A nullable primitive target
  (`x !is Int?` of an `Any?`) is no target of `operatorTarget` and stays reported (Q563).
- Golden changes: new `nullable_smart_cast_final_class` (the ticket's form; argument, local, `?.`, elvis, `== null`, result, a nullable interface target `Named?`, an open
  class operand, an `Any?` operand, a type-parameter operand, a nested `when` with `null ->` inside `if (s is Sq?)`, `s is Sq || s == null`, a `when` branch `null, is Sq ->`;
  null, `Sq` and another class each; output checked against Kotlin's semantics by hand). `template_var_switch_edges.go`: `_t1 := s.(*Sq)` is
  `_t1 := rt.AsOrNilCast[*Sq](s, "Sq")` (same output, the case calls `nullable` with non-null values only).
- Deviations from ticket/spec (+ ADR link): `rt.AsOrNilCast` instead of the ticket's suggested `rt.AsOrNil` (same result on every value Kotlin allows; keeps the
  ClassCastException on heap pollution). Beyond the named form: a nullable interface target, open class / `Any?` / type-parameter operands, Go struct targets (same code path).
- Findings / open questions added to docs/open-questions.md: Q559 resolved; Q562 (a type switch branch `is Sq?` does not match null, silently wrong, new ticket
  P-216), Q563 (reported forms: `Any?` smart cast to `Int?`, type tests / smart casts / printing / `==` of `Iterator` values; drop, documented).
- Verification (targeted only, owner rule; one run for P-212 and P-213): see P-213's note.
