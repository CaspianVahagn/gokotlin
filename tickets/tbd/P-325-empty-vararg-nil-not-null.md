# P-325 · **Silently wrong.** An empty `vararg` array is a nil Go slice that a nullable array reads as `null` (MK-17)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | — |
| Route | major (codegen: arrays / nullability) |
| Spec | docs/dialect.md (varargs, arrays, null safety) |

## Goal
An empty `vararg` array assigned to an `Array<T>?` stays non-null: `ppOpts = opts; ppOpts!!` must not throw when no argument was passed.

## Scope
- in: the nil-vs-null representation of arrays (and `ByteArray` / primitive arrays) that came from an empty `vararg`, `arrayOf()`, `emptyArray()`; every place a nullable array is tested against null (`!!`, `?.`, `?:`, `== null`, smart casts).
- out: lists (not affected, check and say so in the completion note).

## Acceptance criteria
- [ ] goktmark repro: `fun f(vararg opts: Int) { var a: IntArray? = null; a = opts; println(a!!.size) }` with `f()` prints `0` (today a NullPointerException); the same for `Array<String>`, `ByteArray`.
- [ ] golden `vararg_empty_nullable_array` (new) covering assignment, `!!`, `?.size`, `?: x`, `== null`.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-325, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).
