# P-365 · `ByteBuilder?` compiles (goktmark MK-36)

| Field | Value |
|---|---|
| Stage / WP | post-POC (P-333 follow-up) |
| Depends on | P-333 |
| Route | drone |
| Spec | `docs/dialect.md` (ByteBuilder), ADR-0053 amendment P-333 |

## Goal
A nullable `ByteBuilder` (`var buf: ByteBuilder? = null`, `buf == null`, `buf!!`, smart cast, `?.`) compiles to the nil-able `*rt.ByteBuilder`.

## Scope
- in: TypeMapper for `kotlin.text.ByteBuilder?`, `==` / `!=` null, the implicit cast after a null check, `?.` / `?:`.
- out: other stdlib classes.

## Acceptance criteria
- [ ] golden `byte_builder_nullable` (local, property, parameter, result; lazy init `buf ?: ByteBuilder().also { buf = it }`); today the errors are `unsupported: type kotlin.text.ByteBuilder?`, `unsupported: operator EQEQ on kotlin.text.ByteBuilder?, kotlin.Nothing?`, `unsupported: implicit cast from kotlin.text.ByteBuilder? to kotlin.text.ByteBuilder`.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Found by goktmark GM-09 (MK-36, `util/Util.kt`, workaround `lateinit var` + flag at 2 sites).

## Completion note (2026-12-17)

Done. `TypeMapper` maps a nullable stdlib class whose Go type is already a nil-able pointer (`NIL_POINTER_STDLIB`, `kotlin.text.ByteBuilder` only) to that pointer: `map(ByteBuilder?)` is `*rt.ByteBuilder` (`nullablePointerType`), `isNilable` is true for it (`isNilablePointerStdlib`). The null compare (`EQEQ` with `nil`), the smart cast (`from == target` in `typeOperator`) and the elvis then take the existing nil-able pointer paths. `StringBuilder?` is not added (it is out of scope; `boxedElem` already excludes it, and it is not in the set).

- Golden `byte_builder_nullable` (local, property, parameter, result, lazy init `buf ?: ByteBuilder().also { buf = it }`, `?.`, smart cast, `!!` on a property). `.out` written from Kotlin semantics.
- Known gap, not in scope: `x?.length` where `x` is already smart-cast to non-null `ByteBuilder` (a Kotlin warning) still fails with `operator EQEQ on kotlin.text.ByteBuilder, kotlin.Nothing?`. The golden avoids it.

Verification: `goldenTest -Pcase=byte_builder_nullable` pass; full `goldenTest` 612 passed; `:compiler:backend:test :compiler:driver:test` pass.
