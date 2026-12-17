# P-378 · A smart cast of another object's stable `val` property re-asserts at each use (Q881, P-370 follow-up)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, from P-368 / P-370) |
| Depends on | P-370 |
| Route | major (lowering of `is` + smart cast) |
| Spec | `docs/research/2026-12-goktmark-cpu-profile.md` (cause 2), Q881 |

## Goal
`if (h.last is Text && h.last.start == s) { h.last.value = .. }` asserts `h.last` once, as P-370 does for a local `val` or parameter.

## Scope
- in: a smart cast whose subject is a `val` property Kotlin considers stable (final class, no custom getter, same module) of a receiver that is itself stable; with and without `else`; `when (h.last) { is T -> }`. Bind the receiver's field into a temporary once (`if _t1, _t2 := h.Last.(*Text); _t2 && _t1.Start == s`). Kotlin's stability rules decide, not a source pattern (tree, not text).
- out: `var` properties, open / custom-getter properties (not smart-castable in Kotlin).

## Acceptance criteria
- [ ] golden `smart_cast_property_subject`: the cases above plus a negative case (a property Kotlin does not smart-cast keeps the explicit cast); no `rt.Is[` followed by `x.(T)` of the same operand in one condition.
- [ ] `smart_cast_if_else` `viaReceiver` pin updated to the bound form.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
The value of `h.last` cannot change between the test and the use only because Kotlin says the property is stable; a single read is then also what Kotlin's semantics allow.
