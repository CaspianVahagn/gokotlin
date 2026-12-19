# P-414 · Build failures: generic `T?` of a primitive array, `when` temporary of mixed Go types, enum entry bodies, `runCatching` of Unit (Q589, Q808, Q196, Q1022)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (open-questions decisions, owner 2026-12-19) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md; the rows in docs/open-questions.md |

## Goal
Four constructs that stop the build today (loud, never silent) compile and run as Kotlin.

## Scope
- in: Q589: `uncheckedOrNull<ByteArray>(b)?.size`: `optResult` must read `.Value()` (or the nil-able form) for a primitive-array type argument, not `.Ptr()`. Q808: a value temporary of a `when` / `if` is typed by the Go types of its branches where they disagree with the IR type (`Int?` vs `List<Int>?`: use the common Go type, `any` if needed). Q196: `ClassLowering`, `DataClassLowering`, `NestedClassLowering`, `LocalObjectLowering` visit enum entry bodies (anonymous objects, nested classes, `init`, a `val extra = listOf(1, 2).sum()`), or a clear diagnostic per construct where Go cannot express it. Q1022: `runCatching { }` of a `Unit` block: `Unit` as a type argument of `rt.Result` (`Result[struct{}]`).
- out: new features beyond these four.

## Solution (decided with the owner 2026-12-19)
One golden per row (repros in the rows; /tmp/triage/r/ files may be gone, rebuild them from the row text).

## Acceptance criteria
- [ ] goldens `generic_opt_primitive_array`, `when_temp_mixed_go_types`, `enum_entry_body_lowered`, `run_catching_unit` compile, vet clean, run as Kotlin
- [ ] Q589, Q808, Q196, Q1022 closed
- [ ] Definition of Done (CLAUDE.md) satisfied
