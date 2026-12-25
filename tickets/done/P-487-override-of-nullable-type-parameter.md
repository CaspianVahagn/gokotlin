# P-487 · Override for one type argument of a member with `T?`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-480 |
| Route | major |
| Spec | docs/dialect.md; ADR-0003 |

## Goal
`interface Source<T> { fun next(): T? }`, `class Ints : Source<Int> { override fun next(): Int? }` compiles.

## Evidence
Q1222: a diagnostic with a position since P-480, Go that did not compile before. The way out is `fun next(): T` with `Source<Int?>`.

## Scope
- in: the override gets the `rt.Opt[int]` of the member it implements, as `TypeMapper.optParam` / `optReturn` do for a `Segment?`; results, parameters, properties; calls through the class and through the interface

## Acceptance criteria
- [x] goldens with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: an override of a `T?` for one type argument has the Go type of the member it implements (`class Ints : Source<Int>`: `Next() rt.Opt[int]`), for results, parameters and properties, at every
  level of a hierarchy and for inherited members. `TypeMapper.optOverride` finds the `U` of the `rt.Opt[U]` through the overridden members (IR, no names); `IrToGo` stores and reads such values,
  `ClassCodegen` writes the signatures, accessors and companion forwards and checks them, `OptReads` shortens the reads. The code around the override keeps the ordinary `Int?` (`*int`), fields too.
- Review round: the null that an inlined call leaves as its value (`= xs.getOrNull(1)`, `run { null }`) went into the `rt.Opt` as `rt.OptBox(nil)`, Go that does not compile. Fixed in `IrToGo.toOpt`, which every store
  into an `rt.Opt` goes through: it is `rt.None[int]()`. The same was wrong before this ticket for an ordinary generic function or class (`show<Int>(xs.getOrNull(1))`) and is fixed with it
- Still a diagnostic (golden `override_nullable_t_errors`): a covariant type, one method for two supertypes with different Go types, `Unit` / `Nothing` as the type argument, a nullable type parameter as the type argument of the
  supertype (`class Z<A> : Source<A?>`, P-510). A function type and a `T?` used as in `List<T?>` compile since P-491
- Goldens: `override_nullable_t*` and `generics_null_of_inlined_call`, `.out` from JVM Kotlin 2.4.21. Changed golden: `member_type_mismatch_errors` (three diagnostics gone, `IntSource` and `Delegated` compile now)
- Deviations from ticket/spec: none, no ADR. `documentation-static/` is not rebuilt (once per batch); the sources in `../gokotlinDocs` are updated
- Findings: P-489 (silently wrong), P-490, P-491, P-492; Q1241, Q1242. Q1222 closed
- Verification (final state, with P-491 and P-492): `./gradlew goldenTest` 827 passed, 0 failed, 0 skipped; `:compiler:goast:test` 58, `:compiler:backend:test` 45, `:compiler:driver:test` 318 (2 skipped), no failure. `gofmt -l` of the new goldens prints nothing, `go vet` runs in the golden runner.
  Not run: the full gate (`check`, `e2eTest`, `launcherCheck`)
