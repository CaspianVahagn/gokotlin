# P-645 · Small findings of ray-trace and 3d-transform

| Field | Value |
|---|---|
| Stage / WP | S6 / S8, after 0.20.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
The generated Go of the two math showcases has no needless temporaries and the messages point to the cause.

## Evidence
GG-004 to GG-013, GG-017 and GG-018, each with its smallest example, in `~/development/gokotlin/gokt-gg/ray-trace/docs/gokotlin-findings.md` and `~/development/gokotlin/gokt-gg/3d-transform/docs/gokotlin-findings.md`: init check at every read of a companion `val`; `find(x)?.t ?: d` through a pointer; `h := _t1` after `?: continue`; constant indices of `g[0, 1] += x` in temporaries; receiver `v_`; names of non-ASCII functions; `const val` with a non-ASCII name read as a number (`ConstReferences.kt`); `(math.Pi)`; a misleading hint for a missing import of an own `times`; `flatMap` inside `mapOf` through a pointer to a slice; library functions differ from the JVM in the last digit (docs).

## Scope
- in: triage each one, fix or close as by design in `CHANGELOG.md`
- out: GG-016 (a fault of gg), GG-001 (Q1360)

## Acceptance criteria
- [x] every finding has a decision; goldens for what changed
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- All findings reproduced on lane-021 before the change.

| Finding | Decision |
|---|---|
| GG-004 companion constants lazy | fixed: a construction from constants that nobody can see is eager (`var VecUp`), ADR-0017 amendment (`isInertConstruction`, asked by `GoNames` and `Evaluation`) |
| GG-005 pointer in `hit?.t ?: x` | fixed (`UnitElvisLowering`): the safe call's null branch is the right side when the value between would be a box. The second test could not be true, so no effect analysis is needed |
| GG-006 `h := _t1` | fixed (`GoTidy.named`): the temporary takes the name when nothing between names it or writes the temporary |
| GG-007 constant indices in temporaries | fixed (`SingleUseTemporaries.constants`): non-negative constants and `const val`s of them; a negative index keeps its temporary (`xs[-1]` does not compile in Go) |
| GG-008 receiver `v_` | fixed: two letters of the type (`ve`), not a parameter or local of a member, not `it`; else `v_` as before |
| GG-009 `__V`, `__V_2` | fixed: a name without a letter, digit or `_` is its code points (`U00D7`), so two of them do not clash and there is no warning |
| GG-010 Greek `const val` | fixed (`ConstReferences`; the same ASCII pattern in `CollectionChainFusion`) |
| GG-011 `(math.Pi)` | fixed (`GoTidy`: a name or `pkg.Name` in parentheses) |
| GG-012 last digit of `sin`, `pow` | by design: documented in `docs/dialect.md` (kotlin.math), `CHANGELOG.md` Won't fix |
| GG-013 `go mod tidy` warning | new ticket P-670 (the code is the launcher, changed by another lane); not reproduced |
| GG-017 hint for Go integer types | fixed: the hint is given when the package of the right side's type declares the operator, and names that import (own operators too) |
| GG-018 `*[]T` in `flatMap` inside `mapOf` | fixed (`MutableLists`): the component of `to` whose type is a read-only list borrows |

- Goldens: new `companion_eager_value`, `safe_elvis_value`, `small_go_names`, `operator_import_hint`; existing ones regenerated (receiver names, no box in elvis, no index temporaries, `math.Pi`, temporaries that take the local's name, `value_class_multi_field_uses` eager `SegmentEmpty`); `gokt/` synced.
- Verification: 306 golden and debug cases (chosen by pattern from the existing Go) pass, plus 9 with `.escape` / diagnostics; the four new ones also with `--prod`; `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib`, `launcherSync`, `launcherCheck` (with `TMPDIR` outside `/tmp`) green; probes equal to JVM Kotlin, normal and `--prod`. Not run: full `goldenTest`, `goldenProdTest`, `e2eTest`, `interopTest`.
