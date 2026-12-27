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
- [ ] Golden with the nullable forms
- [ ] Definition of Done (CLAUDE.md) satisfied
