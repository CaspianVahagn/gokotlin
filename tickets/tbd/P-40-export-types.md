# P-40 · Export 4: constructors, properties, interfaces, sealed, collections

| Field | Value |
|---|---|
| Stage / WP | S6.1, S6.5 (plan) |
| Depends on | P-37, ADR-0030 decisions #7 #12 #15 (owner) |
| Route | scout |
| Spec | docs/adr/0030-export-to-go.md (section 4, table), plan S6.5, ADR-0004, ADR-0019, docs/open-questions.md (Q64 Q285 Q290 Q291 Q292) |

## Goal
What a Go consumer sees for classes, data classes, enums, objects, interfaces, sealed hierarchies, generics, nullables and collections is documented and tested from Go, including a Go type that implements a Kotlin interface and is passed back into Kotlin.

## Open decisions
| # | Question | Options | Assumed (recommendation) |
|---|---|---|---|
| 7 | Properties: fields or accessors | A keep fields (+ methods for custom / open); B always methods; C val -> method | A |
| 12 | `rt` types in public signatures | A accept + record; B wrap; C diagnostic | A |
| 15 | `MutableList` / `List` / nullable | A keep ADR-0004 / ADR-0019 forms; B diagnostic for `MutableList`; C struct | A |

## Scope
- in: tests and the small fixes they reveal: `NewX` / `newX` by visibility, `NewX(...)` on generics (`NewBox[T]`), enums (`ColorEntries`, `ColorValueOf`, `String()`), objects (`Registry`, the type `RegistryType`), data classes (`Copy`, `Equals`, `HashCode`, `String`: documented that `==` on pointers is not Kotlin `==`), sealed interface closed for Go + type switch, open interface implemented by a Go type and passed back (`Named` of the spike, a `fun interface` implemented by a Go func `HandlerFunc`), `MutableList` parameter `*[]T` (`Total(&xs)`) and result, `List` / `Map` / `Set` / nullable parameters and results, `rt.Pair` / `rt.Result` in results, an exception class from Go (`errors.As`); every row of the ADR table is one assertion; the dialect chapter table is generated from what the test proves.
- out: subclassing open classes (P-41), `@Throws` (P-39), suspend (P-42), top-level `typealias` export (Q287, own ticket if wanted).

## Deliverables
- `tests/interop/export_types/` (Kotlin library, Go test per table row); `tests/golden/export_types` (`.go` for the shapes).
- Fixes found by the test, listed in the Completion note; `docs/dialect.md` "Export to Go" table of shapes.

## Acceptance criteria
- [ ] A Go type implementing the Kotlin interface `Named` is passed to a Kotlin function and called back; a sealed interface cannot be implemented from Go (documented: the compile failure is not tested, the type switch is).
- [ ] `Total(&xs)`: Go's slice sees the append Kotlin made; a nil `List?` parameter reads as null in Kotlin.
- [ ] The doc table equals the tested behaviour; Q64 resolved; Q285 / Q291 / Q292 documented.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Spike `/tmp/p01` already did most of these calls by hand: they work today; the ticket makes them regression-proof.

<!-- On completion: append the Completion note (see TEMPLATE), git mv to tickets/done/, tick it in tickets/README.md -->
