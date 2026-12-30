# P-866 · An inherited `compareTo` without reflection

| Field | Value |
|---|---|
| Stage / WP | S9, 0.23.0 |
| Depends on | P-856 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
`rt` compares objects of a class that inherits `compareTo` through a typed Go method.

## Scope
- in: `compareToWider` in `rt/compare.go` looks the method up by reflection: about 1.2 microseconds and 6 allocations for each comparison in `sorted()`, `maxOf` and generic functions
- in: a class that inherits `compareTo` from a base class, a value class whose `compareTo` comes from an interface, `Comparable<Any>` used as a `Comparable<Int>`

## Acceptance criteria
- [ ] No `MethodByName` in `rt`; benchmark before and after
- [ ] goldens `comparable_compare_to`, `comparable_of_wider_type` unchanged in output
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Reflection is a stated hazard (docs/dialect.md); the owner wants typed ways.
