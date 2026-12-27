# P-751 · **Silently different.** `fun marshalText(): Array<UByte>?` is called by `encoding/json` by itself

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
A member that only looks like a Go method that Go calls by itself is renamed whatever the nullability of its byte slice (P-445).

## Evidence
Found while doing P-746. `GoNameRules.pickedUpByGo` (`codegen/GoNames.kt`, `bytes`) asks for a non-null type, but `Array<UByte>?` is the same Go `[]uint8`.

`class A { val n = 1; @Throws(Exception::class) fun marshalText(): Array<UByte>? = arrayOf(34u, 97u, 34u) }` is `func (a *A) MarshalText() ([]uint8, error)` and `json.marshal(A())` calls it (`"\"a\""`); with the non-null result it is `MarshalText_` and the text is `{"N":1}`.

## Scope
- in: `MarshalText`, `MarshalBinary`, `UnmarshalText`, `UnmarshalBinary`, `AppendText`, `AppendBinary` with nullable slices
- out: —

## Acceptance criteria
- [x] Golden with the nullable forms
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `GoNameRules.pickedUpByGo`: `bytes` takes a nullable slice and a non-null type parameter (`Box[[]uint8].MarshalText`); `anyParam` takes every type that is `any` in Go (`fun equals(other: Comparable<*>)` was the `Equals(any)` that `rt.Equals` calls: `a == b` was true where the JVM says false). The other entries (`String`, `GoString`, `Error`, `HashCode`, the Boolean result) have another Go signature when nullable (`*string`, `*int`, `*bool`).
- Deviations from ticket/spec: the two neighbours above (the brief asked to check the rule).
- Findings / open questions added: none.
- Verification: golden member_marshal_nullable; goldens member_named_string, member_named_string_stringer.
