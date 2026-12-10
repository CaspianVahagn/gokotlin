# P-158 · Named Go map and slice types are constructible: `Filters()` -> `make(client.Filters)` (GK-019)

| Field | Value |
|---|---|
| Stage / WP | binder / interop, genki findings 2026-12-10 |
| Priority | high (major in genki) |
| Depends on | — |
| Route | scout |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-019"; `docs/dialect.md` "Go binding stubs"; ADR-0009 |

## Goal
A defined Go map type (`type Filters map[string]map[string]bool`, `http.Header`) has a zero-argument constructor in its stub that lowers to `make(T)` (a nil map would panic on write); a defined slice type gets `T()` -> `T{}`.

## Problem
`val h = Header()` -> `unsupported: constructor of Header (a Go type without a zero-value constructor)`.

## Scope
- in: stub + lowering for `X()`; methods on the value (`f.add(...)`) keep working; the value is usable where the stub expects `X`.
- in (optional, only if cheap): `X(m)` from a Kotlin `Map` / `List` of matching key/value types as the Go conversion `pkg.X(m)`.
- out: other defined types without a zero value.

## Acceptance criteria
- [x] interop/golden case with `http.Header()` (set a header, read it back) builds and runs; generated Go is `make(http.Header)`
- [x] a binding golden / StubGeneratorTest pins the stub text of the new constructor
- [x] `docs/dialect.md` + docs site `interop/` page updated; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: the stub of a defined Go map type that stays a class (`http.Header`, `url.Values`, moby `client.Filters`) gets `@GoName(recv = "make") public constructor()`, a defined slice type `@GoName(recv = "empty") public constructor()` (`compiler/driver/.../stubgen/PackageStub.kt` `emptyConstructor`); `compiler/backend/.../codegen/GoCalls.kt` `constructor` lowers them to `make(pkg.T)` / `pkg.T{}` (type arguments of a generic one go through the same checks as the struct zero value). Kotlin holds the value as the Go value (`recv = "value"` class), so methods (`h.set`, `h.get`, `h.values`, `clone`, `del`) and passing/assigning it (`req.header = Header()`) work unchanged. `GoName` KDoc lists the new recv tokens. Golden `go_named_map_slice` (`http.Header`, `url.Values`, `sort.StringSlice`, set/read back, field assignment); `StubGeneratorTest` "a defined map type with methods is made by make, a defined slice type by an empty literal (P-158)" pins the stub text and that func / integer / struct / aliasable map types get no such constructor. Docs: `docs/dialect.md` (stub table, Calling Go structs paragraph), ADR-0009 #7, docs site `interop/bindings.mdx`, `interop/calling-go.mdx`.
- Deviations from ticket/spec (+ ADR link): the optional `X(m)` conversion from a Kotlin `Map` / `List` was not done (it would alias the Kotlin map, and `Map<String, MutableList<String>>` is a different Go type than `map[string][]string`); see Q504. ADR-0009 amended in place (#7).
- Findings / open questions added to docs/open-questions.md: Q504
- Verification: see the P-163 note (one run for the three tickets): `./gradlew build` PASS (goldenTest 390/390, launcherCheck OK, `:compiler:driver:test`, `:cli:test`), `e2eTest` PASS (23 passed, 0 failed).
