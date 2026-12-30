# P-854 · A null collection against a null `Any?`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.4 |
| Depends on | - |
| Route | major |
| Spec | compiler/backend |

## Goal
`==` of an `Any?` and a nullable `List`, `Set` or `Map` tells null from empty.

## Scope
**Silently wrong**, on the JVM `true`:

```kotlin
class Box(var a: Any?, var l: List<Int>?)
fun main() { val b = Box(null, null); println(b.a == b.l) }
```

And after an empty list in `a` and null in `l`: `true`, on the JVM `false`. The operands go to `rt.Equals` without `rt.SliceOrNil` / `rt.MapOrNil` (`referenceEquality` in `IrToGo.kt`).

- in: every place where a nullable collection meets an `Any?`: `==`, `!=`, `in`, `contains`, `indexOf`, a `when` branch, keys and values of `Pair`, a generic `T`

## Acceptance criteria
- [x] golden with the output of JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: 2026-12-31)

## Notes
Found by the agent of P-828 (2026-12-30); not new in 0.22.3.

## Completion note

- Date: 2026-12-30
- Cause: a nullable list, array, map or set is a Go slice or map whose nil is null. As an operand of `rt.Equals` it became an `any` that holds a nil slice, which is the empty list there. Assignments to an `Any?` already went through `rt.SliceOrNil` / `rt.MapOrNil`; the operands of an equality did not.
- Fix: `IrToGo.nullable` wraps such an operand in the four places that write an `rt.Equals` with an operand of another static type: `==` / `!=` (`referenceEquality`), `equals` (`anyCall`), the operands of `equalsWithNull`, and the branch of `LinkedHashMap` / `LinkedHashSet`. `rt.Equals(b.A, b.L)` is now `rt.Equals(b.A, rt.SliceOrNil(b.L))`. A type that is not nullable, and two collections of the same kind, give the same Go as before.
- `t === a` of a type parameter against another type had the same fault: `rt.Same(rt.Erase(t), a)`. That form costs about 18 ns more (71 to 89 ns for a class, the same allocations). `===` of two values of the same `T` is unchanged. It is the one existing golden that changes, `identity_type_param`, in two places: a `T` against an `Any?`, and a `T?` against a `T`.
- Already right, checked against the JVM with null, empty and full on both sides: `in`, `contains`, `indexOf`, `remove`, `count { it == null }`, map keys and values, `Pair`, `Triple`, data classes, `Result`, `==` of a `T`; and the ways into an `Any?`: arrays, collections, `buildMap`, sequences, channels, `async`, `flow`, `withContext`, `lazy`, `fold`, string templates.
- Golden `nullable_collection_meets_any`; a test in `HeaderLibraryRoundTripTest`.
- Q1501: `docs/dialect.md` names `Triple` and `IndexedValue` beside `Pair` in the limit about arrays; the behaviour is unchanged.
- Finding, not fixed (older): a value class over a nullable list, `value class Ids(val xs: List<Int>?)`: `Ids(null)` in a `T` reads as null.
- Deviations: none.
- Verification, P-854 to P-856 together after the last change of the compiler: full `goldenTest` 1305 passed, 0 failed, 0 skipped; `:compiler:backend:test` 60, `:compiler:driver:test` 361 (2 skipped), 0 failed; `compareJvm -Pseed=1`: 990 programs, 976 the same, 6 refused as documented, 8 different with known causes, none new; `gofmt`, `go vet` and `go test` in `rt`. The new goldens also with `--prod`. Not run: full `goldenProdTest`, `e2eTest`, `launcherCheck`, the sample projects. The docs site is not changed here.
