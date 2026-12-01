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
- [ ] `object Counter { var n = 0; fun inc() = ++n }` -> single shared `*counter` instance; two call sites mutate the same state
- [ ] object with side-effecting initialiser runs it once, on first access, proven by `.out` ordering
- [ ] `class P { companion object { fun origin() = P(0,0) } }` emits `func POrigin() *P`; call site `P.origin()` -> `POrigin()`
- [ ] companion `const val` emits a Go `const`
- [ ] objects with const-only init use no `sync.Once`
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Init order: Go package init is eager and order-sensitive; `sync.Once` accessor keeps Kotlin lazy semantics. Initialisers referencing other objects must go through accessors.
- Exported/unexported follows D22 on the prefixed name.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
