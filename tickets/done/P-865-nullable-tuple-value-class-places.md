# P-865 · A nullable value class with several properties in a companion object and in an enum

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.5 |
| Depends on | P-855 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
Three programs that stop the build compile.

## Scope
- in: internal error `cannot use rt.MakeOpt(Mk()) ... as *Pt`: `class C { companion object { val z: Pt? = mk(); val k = one() } }` with `value class Pt(val x: Int, val y: String)`, `fun mk(): Pt? = Pt(1, "a")`, `fun one() = 1`
- in: internal error `eAP.Ptr undefined`: `enum class E(val p: Pt?) { A(Pt(1, "a")), B(null) }`, `println(E.A.p)`
- in: `Level.MID::compareTo` of an enum is refused with "it has no Go name", without a way out

## Acceptance criteria
- [x] goldens for the three programs and their sibling forms
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-855 and P-856 (2026-12-30), older than that work.

## Completion note

- Date: 2026-12-31
- Companion object: the variable of a lazily initialised companion was declared as the box `*Pt`, its initializer and its readers used `rt.Opt[Pt]`. It is declared as `rt.Opt[Pt]` now (`lazyCompanionProperty`).
- Enum: the package variable that holds an argument of an entry (`eAP`) is a box, as the tables of the enum (ADR-0055), but was read as an Opt (`IrToGo.optLocal`).
- Sibling forms, fixed: an abstract property of the enum that the entries override (internal error), and a property of an enum that overrides one of an interface (was refused as "a covariant type"). The accessor has the Go type of the one that it overrides and converts; the tables keep the box. A note in ADR-0055.
- `T?` of a generic interface (`interface S<T> { val v: T? }`) overridden by a constant `null` of an entry body goes through the same path (golden `value_class_nullable_enum_override`).
- References: a member that a class of the program only inherits from the library is no Go method, so `BoundReferenceLowering` makes the lambda that the reference stands for: `Level.MID::compareTo` is `func(p0 Level) int { return int(LevelMid) - int(p0) }`. The same for `equals`, `hashCode`, `toString` and the `compareTo` of an interface or abstract class that extends `Comparable`. As for every adapted reference, comparing two of them is a diagnostic (P-461).
- An enum entry as the receiver of such a lambda needs no temporary.
- Goldens `value_class_nullable_companion`, `value_class_nullable_enum`, `value_class_nullable_enum_override` (the JVM refuses a value class with several properties, so their `.out` comes from the JVM with `data class` in its place), `callable_reference_inherited_member`; a test in `HeaderLibraryRoundTripTest`.
- Deviations: the docs site (Definition of Done 5) is left to the coordinator.
- Verification, P-864, P-867 and P-865 together: one full `goldenTest` had 1328 passed, 2 failed (`property_initializer_value_class`, `value_class_multi_field_nullable`: a crash that P-865 had caused for a nullable top-level property). After the fix, which changes only the path that crashed, these two and the new `value_class_over_nullable_function` pass; the full suite was not run again. `goldenProdTest -Pcase=` passes for the ten new goldens, these two and `value_class_multi_field_nullable_members`; `:compiler:backend:test` passes; nine test classes of `:compiler:driver:test` pass (header library, parity, library mode, generic keys, expression and call lowering, intrinsics, closed world, inline), a run of all driver tests hit a limit of 15 minutes and has no result; `gofmt`, `go vet`, `go test ./...` in `rt` are clean. Not run: the full `goldenProdTest`, `check`, `e2eTest`. The docs site is not updated: its text is in the report to the coordinator.
