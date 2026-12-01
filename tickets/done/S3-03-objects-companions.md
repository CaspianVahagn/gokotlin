# S3-03 · `object`, `companion object`

| Field | Value |
|---|---|
| Stage / WP | S3.3 (plan) |
| Depends on | S3-01 |
| Route | drone |
| Spec | docs/spec/04-type-system.md#objects-enums-s3-03-s3-04 |

## Goal
Lower singletons and companion objects to package-level instances and functions.

## Scope
- in: `object Config` -> `var Config = &config{}`; lazy init with `sync.Once` only when initialiser is non-const; `object` members as methods on the instance.
- in: `companion object` members -> package-level funcs/vars prefixed with the class name (`PointOrigin`); `const val` in companion -> Go `const`; `@JvmStatic` ignored.
- in: `object : Iface { ... }` anonymous objects as local struct types + instance (with S3-05 present).
- out: companion implementing interfaces / extension on companion (rare; unsupported diagnostic with .kt position); inheritance of objects (S3-06).
- out: `@GoName` / export concerns (S6).

## Deliverables
- `tests/golden/objects.kt` + `.out` + `.go` (new) – singleton counter, lazy init order, companion factory, const
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/ObjectLowering.kt` (new) – object instance + init-once; companion flattening
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/ObjectCodegen.kt` (new)
- `docs/dialect.md` – "Objects and companions"

## Acceptance criteria
- [x] `object Counter { var n = 0; fun inc() = ++n }` -> single shared `*counter` instance; two call sites mutate the same state
- [x] object with side-effecting initialiser runs it once, on first access, proven by `.out` ordering
- [x] `class P { companion object { fun origin() = P(0,0) } }` emits `func POrigin() *P`; call site `P.origin()` -> `POrigin()`
- [x] companion `const val` emits a Go `const`
- [x] objects with const-only init use no `sync.Once`
- [x] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Init order: Go package init is eager and order-sensitive; `sync.Once` accessor keeps Kotlin lazy semantics. Initialisers referencing other objects must go through accessors.
- Exported/unexported follows D22 on the prefixed name.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `object` is a struct (as a class, `codegen/ClassCodegen.kt` `declare`) and one value: a constant-initialiser object is `var Counter = newCounter()`; an object with a non-constant initialiser gets `counterValue`, `counterOnce sync.Once` and the accessor `Counter()`, and every use of the object (`IrGetObjectValue`, `ClassCodegen.objectValue`) calls it. A companion object's members are package-level: `fun origin()` -> `PointOrigin()`, `const val ORIGIN_NAME` -> `const PointOriginName`, a companion `var` with a backing field -> package variable; the companion's receiver is dropped at the call site (`Builtins.classify` treats a companion member as a package function/property). Names: `GoNames.kt` (`objectEntries`, `companionEntries`, `objectGlobal` / `objectInstance` / `objectOnce`). `ClassLowering` skips companion objects, so their initialisers stay as package-variable initialisers. Golden `tests/golden/objects.kt` (singleton counter with two call sites, lazy init printed once in `.out`, object reading another object through its accessor, companion factory, companion const and var) and `tests/golden/objects_unsupported.kt` (companion implementing an interface, extension on a companion, companion init block, object inheritance, anonymous object).
- Deviations from ticket/spec:
  - No `lower/ObjectLowering.kt` and no `codegen/ObjectCodegen.kt`: the object and companion code is small and needs the private member helpers of `ClassCodegen` (`method`, `constructor`), so it lives in `ClassCodegen` (`objectInstance`, `objectValue`, `declareCompanion`). The only lowering change is the companion skip in `ClassLowering.lowerClass`.
  - A constant object's value is `var Counter = newCounter()` (the constructor function, which returns `&counter{N: 0}`), not a literal `&counter{}`, so that the constructor code stays in one place.
  - Companion members are named by the enum rule (`pascal`): `PointOriginName` for `ORIGIN_NAME`.
  - Anonymous objects `object : Iface {}` are reported unsupported (`IrToGo`, origin `OBJECT_LITERAL`) and moved to S3-17 (new ticket).
  - Companion implementing a supertype, extension on companion, companion init block and custom companion accessors are unsupported at their `.kt` position (out of the S3-03 scope).
  - No ADR: the object and companion mapping is the one of the spec table; the eager companion variable is recorded as Q92.
- Findings / open questions added to docs/open-questions.md: Q92, Q93, Q94
- Verification:
  - `mise exec -- ./gradlew goldenTest -Pcase=objects -PupdateGolden` (wrote `objects.go` only; read it before accepting) then `-Pcase=objects` -> PASS
  - `mise exec -- ./gradlew goldenTest -Pcase=objects_unsupported` -> PASS (`.err` written by hand from the diagnostics)
  - `gofmt -l` on `tests/golden/objects.go` -> empty; `go vet` in a scratch module -> clean
  - `mise exec -- ./gradlew check` -> 70 passed, 0 failed (exit 0)
  - `mise exec -- ./gradlew :compiler:driver:irDump -Pfiles=tests/golden/objects.kt` -> dumped the IR used for the design (companion dispatch receivers, `GET_OBJECT`, companion `INSTANCE_INITIALIZER_CALL`)
