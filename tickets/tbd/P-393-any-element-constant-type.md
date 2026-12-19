# P-393 · Constant of a non-default type written into an `Any` collection element keeps its Kotlin type (Q940)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta) |
| Depends on | P-392 |
| Route | major |
| Spec | docs/dialect.md#casts |

## Goal
A constant whose Kotlin type is not a Go default (`3L`, `2.5f`, `3u`, ...) written into an `Any` element of a mutable collection holds its Kotlin type, so `is Long` / `is Float` answer as Kotlin does.

## Scope
- in: `m["a"] = 3L` / `m.put("a", 3L)` of `MutableMap<K, Any>` (and `Any?`), `ys.add(2.5f)` / `ys[i] = 2.5f` / `ys += 3L` of `MutableList<Any>` / `MutableSet<Any>`, `addAll(listOf(...))` if it takes the same path; audit every other write intrinsic that stores a value into an `any` slot (array set of `Array<Any>`, `StringBuilder.append(Any)` does not matter: no type test). Reuse P-392's `typedForAny` / the `exprAs` expected-type conversion rather than a new rule.
- out: anything P-392 already covers (`listOf<Any>(3L)`, `Pair`, `Any` arguments, lambda results are typed).

## Deliverables
- `compiler/backend/.../IrToGo.kt` (or the intrinsic emitters): the conversion at the write site
- `tests/golden/any_element_constant_type/` (new): `.kt` / `.go` / `.out`

## Acceptance criteria
- [ ] `m["a"] = 3L; m["a"] is Long` true, `is Int` false; `ys.add(2.5f); ys[0] is Float` true; same for `UInt`, `Short`, `Byte`, negative constants; Int / Double / String / Char / Boolean unchanged (no conversion noise)
- [ ] golden `any_element_constant_type` green; no other golden `.go` changes without a stated reason
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Q940 row in docs/open-questions.md. Silently wrong today, so before beta.
