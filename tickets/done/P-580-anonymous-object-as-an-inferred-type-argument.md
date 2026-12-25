# P-580 · An anonymous object whose type is inferred as a type argument of an inlined call

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | P-550 |
| Route | major |
| Spec | docs/dialect.md (anonymous objects) |

## Goal
`fun objs(x: Int): List<P> = List(2) { i -> object : P { override fun next(): Int = x + i } }` compiles.

## Evidence (reproduced in lane C, 2026-12-25)
`unsupported: type kotlin.collections.MutableList` and `implicit cast from ObjsObj1 to objs.<anonymous>.<no name provided>`, two messages that name nothing of the program. Kotlin infers `List<<anonymous>>`; the inliner copies the
lambda with the class in it, and the types around the copy (`MutableList<..>` of `result`, the type of the inlined block) still name the class of the original lambda, which is in no file. Also without generics; the same for `xs.map { object : P { .. } }`
where no type is expected. It works with the type written: `List<P>(2) { .. }`.

## Scope
- in: the types that name the original class name the copy (`LocalObjectLowering` knows both, `attributeOwnerId`), with the type arguments of P-550; two copies of one lambda in one function
- in: at least a message that says to write the type, where it cannot be done
- out: a named local class (Q785)

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin: `List(n) { }`, `map { }`, `let { }`, a member of the object read through the inferred type, two calls in one function, a generic function
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: before the inliner runs (`InlinedObjectLowering`, new), the types that name the class of an object in an inlined lambda are given its supertype where no member of its own is used through them (`[]P`, the Go of `List<P>(2) { .. }`); else the class goes to the file and its captured values are arguments of its constructor (`CapturedValues`). An object that depends on the copy (a shared `var`, a local function, an inlined function parameter, a reified type parameter) stays in the lambda and `InlinedObjectTypes` (new) names its copy per inlined body; where a type is around several copies, a diagnostic at the object says what to write.
- Also changed: an object that reads a parameter of an inlined lambda holds the value (`newObjsObj1(i, x)`), not a pointer to the loop variable; golden `anonymous_object_generic_uses` changed for it. `val a = List<P>(2) { object : P { .. it .. } }` as a property was Go that does not compile (`undefined: i`).
- Deviations from ticket/spec (+ ADR link): none. A named local class stays out (Q785).
- Findings / open questions added to docs/open-questions.md: ticket P-586 (`n + o.next()`, silently wrong, found by a probe, also on master).
- Goldens: `anonymous_object_inferred`, `anonymous_object_inferred_packages`, `anonymous_object_inferred_unsupported`.
- Verification: output equal to JVM Kotlin, normal and `--prod` (probes and goldens); the related goldens, `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:checkStdlib`: see the report. The full `goldenTest` runs with the sentinel.
- Docs site: not changed in this lane (shared sources in `../gokotlinDocs`); the text for its pages is in the report to the sentinel.
