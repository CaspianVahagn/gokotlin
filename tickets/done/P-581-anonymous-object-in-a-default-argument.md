# P-581 · An anonymous object in a default argument that reads a parameter

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | P-550, P-551 |
| Route | major |
| Spec | docs/dialect.md (default arguments, anonymous objects) |

## Goal
`fun <T> run(x: T, p: P<T> = object : P<T> { override fun next(): T = x }): T = p.next()` called as `run(3)` compiles.

## Evidence (reproduced in lane C, 2026-12-25)
Since P-550 a diagnostic at the call: "this call leaves out the argument 'p', whose default is an anonymous object that reads `x` of `run`". Before it was Go that does not compile (`undefined: x`), also without generics and for `this` of a member.
The object is lifted to the file (`LocalObjectLowering`) before `DefaultArgsLowering` copies the default to the call, and its constructor call takes the captured values from the function that it was written in.

## Scope
- in: the default is a helper function of the declaration (`DefaultArgHelpers`, made before the object is lifted), or the constructor call carries the values of the call
- in: a captured parameter, an earlier default, `this`, a type parameter; a call from another package

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin: a function, a member, a constructor, a generic function, a call from another package; the diagnostic of `anonymous_object_generic_unsupported` goes
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: the object of a default argument gets the values that it reads as arguments of its constructor call (`CapturedValues.pass` in `LocalObjectLowering`), so `DefaultArgsLowering` copies and substitutes them like any argument; a call from another package uses the helper of P-230. Works for parameters, earlier defaults, `this` (also of an open and a generic open class), type parameters, nested objects, and objects in the lambdas of a default.
- Deviations from ticket/spec (+ ADR link): the diagnostic of `anonymous_object_generic_unsupported` is gone; the golden is now `anonymous_object_default_unsupported` for the one case that is left: an object that shares a `var` of the default itself.
- Findings / open questions added to docs/open-questions.md: none.
- Goldens: `anonymous_object_default`, `anonymous_object_default_more`, `anonymous_object_default_packages`, `anonymous_object_default_unsupported`.
- Verification: output equal to JVM Kotlin, normal and `--prod` (probes and goldens); the related goldens, `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:checkStdlib`: see the report. The full `goldenTest` runs with the sentinel.
- Docs site: not changed in this lane (shared sources in `../gokotlinDocs`); the text for its pages is in the report to the sentinel.
