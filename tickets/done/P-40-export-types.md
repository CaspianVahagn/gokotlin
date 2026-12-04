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
- [x] A Go type implementing the Kotlin interface `Named` is passed to a Kotlin function and called back; a sealed interface cannot be implemented from Go (documented: the compile failure is not tested, the type switch is).
- [x] `Total(&xs)`: Go's slice sees the append Kotlin made; a nil `List?` parameter reads as null in Kotlin.
- [x] The doc table equals the tested behaviour; Q64 resolved; Q285 / Q291 / Q292 documented.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Spike `/tmp/p01` already did most of these calls by hand: they work today; the ticket makes them regression-proof.

<!-- On completion: append the Completion note (see TEMPLATE), git mv to tickets/done/, tick it in tickets/README.md -->

## Completion note
- Date: 2026-12-04
- Summary: tests first, and they found nothing to fix in codegen: every shape of the ADR-0030 table already was what the ADR says. `tests/interop/export_types` (two Kotlin packages `shapes` and `extras`, so `HandlerFunc` and `RegistryType` are exported names) has one Go test per table row (17 tests: `NewPoint` + fields, custom getter as a method, `MeterCreate`, `NewBox[T]` / `Box_map` / `FirstOr[T]`, `String_shout`, data class `Copy` / `Equals` / `HashCode` / `String` and pointer `==`, enum `ColorEntries` / `ColorValueOf` / `String()`, object `Registry` of type `*RegistryType`, a Go type implementing the interface `Named` and passed back (also through a second Kotlin package), `HandlerFunc`, sealed `Expr` type switch, open class `Animal` / `NewDog`, `Total(&xs)` seeing the Kotlin append, `List` / `Map` / `Set`, `*string` / `*int` / nil `List?`, `*rt.Pair` / `*rt.Result`, an exception class through `rt.Try` + `errors.As`). `tests/golden/export_types` (`.export` marker, runs a `main` over the same shapes). The "Export to Go" chapter of `docs/dialect.md` has the table of shapes, row for row what the test proves, with the foot-guns (a `val` field is writable from Go, pointer `==` is not Kotlin `==`, nil `List?` is also an empty list, `rt` types in signatures).
- Fixes found by the tests: none in the compiler. One finding about names: `fun lit()` next to `class Lit` is `Lit_2` and an error in export mode (the P-37 check works as designed; the test renames it).
- Deviations: none. The sealed-interface compile failure from Go is documented, not tested (as the ticket says).
- Open questions: Q64 resolved; Q291 and Q292 resolved (documented + tested); Q285 and Q290 documented (their API-listing half stays with P-43 / P-44).
- Verification: see P-41 (the same run): `./gradlew check e2eTest`, `interopTest`, `goldenTest -Pcase=export_types`, rt gofmt / vet / test.
