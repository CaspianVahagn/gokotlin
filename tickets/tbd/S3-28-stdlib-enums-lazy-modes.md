# S3-28 · Stdlib enum classes, and `lazy` with `LazyThreadSafetyMode` (S3-24 follow-up)

| Field | Value |
|---|---|
| Stage / WP | S3.16 follow-up (plan) |
| Depends on | S3-04 (S3-24 is closed together with this ticket) |
| Route | drone |
| Spec | docs/spec/04-type-system.md#type-mapping-decision |

## Goal
A `enum class` declared in the stdlib (`kotlin.LazyThreadSafetyMode`) is a usable type and value, so that `lazy(mode, initializer)` works with
`LazyThreadSafetyMode.SYNCHRONIZED`, `PUBLICATION` and `NONE` (NONE makes the unlocked rt Lazy, `rt.NewLazyUnsynchronized`, S3-24).

## Scope
- in: the Go mapping of a stdlib enum class (`TypeMapper.classType` only maps user classes today: `kotlin.LazyThreadSafetyMode` is "unsupported:
  type"), its entry reads (`IrGetEnumValue`) and `==` (`operator EQEQ on kotlin.LazyThreadSafetyMode` is unsupported), then
  `stdlib/src/kotlin/Lazy.kt`: `enum class LazyThreadSafetyMode { SYNCHRONIZED, PUBLICATION, NONE }` and the inline
  `lazy(mode, noinline initializer)` (`if (mode == NONE) lazyUnsynchronized(initializer) else lazy(initializer)`), with
  `lazyUnsynchronized` a `@GoIntrinsic("...NewLazyUnsynchronized(\$0)")`.
- out: other stdlib enums (`AnnotationTarget`), `Annotation`.

## Deliverables
- `compiler/backend/.../TypeMapper.kt`, `IrToGo.kt` / `codegen/Operators.kt` – stdlib enum class mapping (type, entry, equality)
- `stdlib/src/kotlin/Lazy.kt` – the enum and `lazy(mode, init)` as above
- `tests/golden/delegation_top.kt` – add `by lazy(LazyThreadSafetyMode.NONE)` and `PUBLICATION` properties (+ `.out`, `.go`)
- `docs/dialect.md` "Delegation and `lazy`", Q122 closed

## Acceptance criteria
- [ ] `lazy(LazyThreadSafetyMode.NONE) { }` calls `rt.NewLazyUnsynchronized`; the other modes `rt.NewLazy`
- [ ] `cd rt && go test -race ./...` green (the rt side exists, S3-24)
- [ ] `./gradlew goldenTest` green, `./gradlew check :stdlib:checkStdlib` green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- The Go type of a stdlib enum is its ordinal named type, as for a user enum (S3-04); the entries of the stdlib enum need Go names
  (`LazyThreadSafetyModeNONE` or the like, per plan §3.2).
- S3-24 found this: the inline `lazy(mode, ...)` with a `noinline` lambda hit "return from an enclosing function inside a lambda" when it was
  compiled; re-check after the enum works.
