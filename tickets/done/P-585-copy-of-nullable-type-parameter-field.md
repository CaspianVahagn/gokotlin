# P-585 · `q.copy(a = 1)` of a `q: Q<Int>` with another `T?` property is Go that does not compile

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | P-551 |
| Route | major |
| Spec | ADR-0021; docs/dialect.md (default arguments) |

## Goal
A default argument that reads a `T?` field of its class compiles at a call that has the type argument.

## Evidence (golden run of master 7e8095d5, 2026-12-25)
A regression of P-551, in no release: `data class Q<T>(val a: T?, var b: T?)`, `q.copy(a = x)` with `q: Q<Int>` gave `q.Copy(rt.OptBox(x), rt.OptBox(q.B))` ("type rt.Opt[int] of q.B does not match *T", golden `override_nullable_t_stdlib`).
P-551 instantiates the types of a copied default: the read of the field has the type `Int?`, while the Go field is an `rt.Opt[int]`.

## Scope
- in: a default that reads a `T?` field and hands it on as `T?`, as `Int?`, in `listOf<Any?>(b)`, `b ?: x`, `b == null`, `"$b"`; members, constructors, extensions, inherited defaults, another package

## Acceptance criteria
- [x] Golden `override_nullable_t_stdlib` as committed; goldens with the output of JVM Kotlin for `Int`, `String`, a class, an enum, a value class, `Int?`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: a read of a field declared `T?` with an instantiated type is the value of the `rt.Opt` (`IrToGo.optFieldType`), as the call of a getter is (`optResultType`); handed on as a `T?` it is the `rt.Opt` itself (`passedOpt`): `q.Copy(rt.OptBox(x), q.B)`.
- Deviations from ticket/spec (+ ADR link): none.
- Findings / open questions added to docs/open-questions.md: none.
- Goldens: `default_arg_type_parameters_nullable`, `default_arg_type_parameters_nullable_packages`.
- Verification: output equal to JVM Kotlin, normal and `--prod` (probes and goldens); the related goldens, `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:checkStdlib`: see the report. The full `goldenTest` runs with the sentinel.
- Docs: none needed, no release had the error.
