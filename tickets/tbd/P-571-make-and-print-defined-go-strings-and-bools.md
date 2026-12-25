# P-571 · Make a defined Go string or bool in Kotlin, print a defined Go scalar without `String()`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | P-540 |
| Route | scout |
| Spec | docs/spec/04 (interop), docs/dialect.md (P-64, P-444) |

## Goal
A defined Go string or bool (`type Name string`, `type On bool`) is made as a defined integer is: `Name("a")`, `On(true)`.

## Evidence (found by P-540; 0.19.0-alpha has it too)
- `Name("a")`, `On(true)`: `Too many arguments for 'constructor(): Name'`. A value comes only from Go: a constant or a function of the package. Since P-540 such a type is a map key
  (`Map<Name, Int>`), so a lookup by a text of the program needs the conversion.
- `"level $High"` and `"n: " + name` of a defined scalar without a `String()` method: `unsupported: value of type ... in a string template`; `println(High)` works.

## Scope
- in: the conversion from `String` / `Boolean` and back (`toString()` of a type without `String()` is its text; decide the name for a type that has one); constant folding as `FileMode(..)` has it, so a
  literal key written twice (`mapOf(Name("a") to 1, Name("a") to 2)`) stays one key (`IrToGo.goScalarConstant`)
- in: a defined float from a `Double`, if it has none
- in: the string template of a defined scalar without `String()`

## Acceptance criteria
- [ ] Goldens for the cases above
- [ ] Definition of Done (CLAUDE.md) satisfied
