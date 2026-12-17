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
