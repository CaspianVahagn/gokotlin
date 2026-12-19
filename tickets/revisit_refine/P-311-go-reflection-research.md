# P-311 · Go reflection and gokotlin: research the hazard, then guidance and checks (owner: later)

| Field | Value |
|---|---|
| Stage / WP | research, owner request 2026-12-14 ("the whole reflection + gokotlin route should later be explored deeper") |
| Depends on | — (P-310's spike measures part of it: write evidence through `reflect`) |
| Route | research |
| Spec | docs/dialect.md "Go reflection: a known hazard" (added 2026-12-14), D19 (Kotlin reflection not supported) |

## Goal
Know where Go reflection makes gokotlin programs behave intransparently, state it, and decide which checks or guidance follow.

## Owner position (2026-12-14)
Reflection is hacky and leads to indirection. gokotlin states reflection as a **known hazard** that leads to intransparent behaviour, and third-party libraries built on reflection are to be used with great care. Generated Go must not use reflection for gokotlin's own features.

## Questions
1. **What Go reflection sees of a gokotlin program**, per construct: classes (pointers to structs, field names capitalised, D22), nullable values (`*int64`), `ByteArray` (P-235), read-only / mutable collections (`[]T` vs `*[]T`), `Map.Entry` (`rt.Entry`), `Pair`, objects, interfaces of the program, function values, `@GoTag` fields, unexported (`private` / `internal`) properties.
2. **Symptoms already met that were reflection underneath**, as evidence: P-235 (`ByteArray` as `any`), P-270 (Go struct values as `any`), P-293 (`Pair` into slog `...any`: `!BADKEY`), Q708 (JSON `null` into a non-null struct), the `zeroValue` limits of ADR-0050 (classes skip constructor, defaults and `init` when Go allocates them).
3. **Third-party reflection libraries** in use or likely: `encoding/json` / `xml` / `gob`, `database/sql` scanning, sqlx, gorm, mapstructure, viper, validator, cobra / pflag, testify (`assert.Equal`), go-cmp. For each: what works, what silently differs (zero values instead of Kotlin defaults, unexported fields ignored, `init` not run), what fails.
4. **Detection:** the binder already loads function bodies (P-310 spike). Can it mark parameters that are read or written by reflection (a "reflection sink"), and should passing a class of the program into one be a warning with a code (like the P-293 `Pair` warning)?
5. **Alternatives to reflection** gokotlin can offer: generated `MarshalJSON` / `Scan` methods, the stdlib DSLs (typed `queryValue<T>`, `decodeJson<T>`), an export of explicit field lists.

## Acceptance criteria
- [ ] research note in `docs/research/` with the per-construct table (question 1), the evidence list (2) and the per-library table (3), each claim checked by a run
- [ ] proposal for checks (4) and alternatives (5) with cost; owner decides; follow-up tickets
- [ ] `docs/dialect.md` hazard section and the docs site updated with the findings
