# P-316 · Indexing and iteration on Go defined map types (`jwt.MapClaims`) (RW-01)

| Field | Value |
|---|---|
| Stage / WP | post-POC (gokt-realword finding RW-01, from P-313) |
| Depends on | — |
| Route | major (stubgen + codegen) |
| Spec | docs/dialect.md#go-binding-stubs-s5-04, ADR-0009 |

## Goal
A Go defined map type with methods (`type MapClaims map[string]any`) can be read, written and iterated from Kotlin like a map.

## Problem
```kotlin
val c = MapClaims()
c["user_id"] = 1       // error: No 'set' operator method providing array access.
```
The stub is a class with only the Go methods.

## Scope
- in: for `type X map[K]V` (with or without methods): `operator get` (returning `V?`), `operator set`, `contains`, `remove`, `size`, iteration (`for ((k, v) in x)`), `X()` producing a non-nil empty map (`X{}`), passing `X` where Go wants `X`; all in place on the Go map (no copy).
- in: if cheap, the same for `type X []T` (index get/set, size, iteration). Otherwise Q-row.
- out: conversion between `X` and `Map<K, V>` beyond what exists today.

## Deliverables
- stubgen + codegen change; golden case `go_defined_map_type` with a local Go package (`type Claims map[string]any` + a method), Kotlin writes, reads, iterates, calls the method, passes it to a Go func
- docs/dialect.md + docs site (`interop/calling-go.mdx`)

## Acceptance criteria
- [x] `val c = MapClaims(); c["user_id"] = 1L; c["user_id"]; for ((k, v) in c) {}` compile and generate direct map operations (`c["user_id"] = int64(1)`)
- [x] deterministic output (no unordered-map iteration in emitters)
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: text in the major report, applied by the sentinel)

## Completion note (2026-12-15)
- Summary: option (a) of the brief, explicit members on the stub class, not (b) `MapClaims : MutableMap<K, V>`. (b) would make the Go type a Kotlin subtype of `Map`: `List<MapClaims>` is a `List<Map<String, Any?>>` and `(Map) -> Unit` a `(MapClaims) -> Unit` in Kotlin, but different Go types (`[]jwt.MapClaims` / `[]map[string]any`), and `x is Map<*, *>` / `as` would be Go type assertions that fail on the defined type; and the inherited `get(K): V?` clashes with the Go method `Get(k) string` of `http.Header` / `url.Values` (an accidental override), so those classes could not have the supertype at all.
  - Stubs (`launcher/src/main/kotlin/StubGen.kt` `containerMembers`; `gokt/StubGen.go` regenerated): a defined map type that stays a class (it has non-hook methods), not generic, whose keys and values need no conversion, gets `operator get` (`V?`, the template of `Map.get`: `rt.Lookup` / `refTarget` `x[k]`), `operator set` (`x[k] = v`), `operator contains`, `containsKey`, `remove` (`delete`, returns `Unit`), `clear`, `size`, `isEmpty()`, `keys`, `values` as `@gokotlin.internal.GoIntrinsic` templates, and `operator iterator(): Iterator<Map.Entry<K, V>>` with `@GoName(recv = "range")`. A defined slice type the same by index: `get` / `set` (`x[i]`), `size`, `isEmpty()`, `iterator(): Iterator<T>`. A name a Go method of the type has is left to the method (`NameScope`, members after the methods): `Header.get` stays Go's `Get`. `X()` stays `make(X)` (P-158; the ticket's `X{}` is the same non-nil empty map).
  - Backend: `ForLoopsLowering` walks a source whose `iterator()` is `recv = "range"` as Go's `range` (map: `for k, v := range x`, slice: `for _, e := range x`; `for (k in x.keys)` / `values` of such a map range the map itself); `GoStub.rangeKind` / `indexRead` (new) say which; `GoCalls.call` reports an explicit `iterator()` call. `IrToGo.intrinsicArg`: an argument of an intrinsic member of a stub class is converted to its parameter type (`exprAs`), not given the printing form of a stdlib `Any?` parameter (`claims["sub"] = null` was `"null"`, a class would have been its `toString`). P-275 evaluation order: `x[i]` of a defined slice type counts as an element read (`Builtins.isElementRead`, also `ptr(x[i])`), `x[k]` of a defined map type as a map read (`isMapGet`), so `listOf(c["n"], bump(c))` reads the entry first.
- Tests: golden `go_defined_map_type` (new: `testing/fstest.MapFS` written, read, walked, passed to `fs.ReadFile`; `url.Values` with Go's `Get` / `Set` beside the free members; `go/scanner.ErrorList` by index and range), golden `go_defined_map_type_unsupported` (new: explicit `iterator()`), e2e `go_map_claims` (new: local Go module of jwt's `MapClaims` shape: `c["user_id"] = int64(1)`, `v := c["user_id"]`, `delete`, `len`, `range`, a Go function that writes into it, the interface `Claims`, a lambda that writes into a captured map, a null value, a call as the receiver, a `map[string]int` (`rt.Lookup` boxes, `?: 0`), evaluation order of map and slice reads, a defined slice type), `StubGeneratorTest` "P-316 ..." (new).
- Docs: `docs/dialect.md` (stub table row, Defined map and slice types paragraph), `docs/spec/06-go-interop.md` (stub mapping paragraph), `stdlib/src/gokotlin/GoName.kt` (`recv = "range"`), `Intrinsics.kt` doc, CHANGELOG Unreleased / New. Docs site left to the sentinel (text in the major report).
- Deviations: the golden binds the standard library only, so the local `Claims`-shaped package is the e2e case (as in P-315). Defined slice types are included (cheap: the same mechanism). A defined map type without methods stays the `typealias` of `Map` (P-14): read and walked already, no `X()` / in-place writes (Q789).
- Findings: Q787 (a Go interface value cannot be cast to a Go class: `token.claims as MapClaims` is reported, the usual jwt way to read parsed claims), Q788 (members left out on a name clash, for generic types and converted keys / values; `remove` returns `Unit`; no `Map` API), Q789 (method-less defined map types).
- Verification: see the major report (stub generator test, goldens, e2e, launcher sync check).
