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
- [ ] `val c = MapClaims(); c["user_id"] = 1L; c["user_id"]; for ((k, v) in c) {}` compile and generate direct map operations (`c["user_id"] = int64(1)`)
- [ ] deterministic output (no unordered-map iteration in emitters)
- [ ] Definition of Done (CLAUDE.md) satisfied
