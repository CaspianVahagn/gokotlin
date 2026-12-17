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

## Completion note
- Date: 2026-12-17
- Summary: the narrowing key of IrToGo (`narrowed`) is a local `val` / parameter symbol or a `PropertySubject(receiver, property)` (`narrowKey`, `stableProperty`): a read of a `val` property with the default getter and a backing field (not `lateinit`, not delegated) of a final class, or a final `val` of an open one, not of a value class or a Go stub (an `IrCall` of the getter or an `IrGetField` of a final field), whose receiver is a read of a local `val`, a parameter or `this` (no implicit cast: `h?.last` / a smart-cast receiver is not narrowed, so the read never moves before the test that makes it safe), of type `Any` or a Go interface (not a type parameter, `Opt`, box or `Iterable`). `if (h.last is Text && h.last.start == s && !h.last.soft())` is `if _t1, _t2 := h.Last.(*Text); _t2 && _t1.Start == s && !_t1.Soft()` with an else (P-370 `guardedElse`), one `if` per conjunct without one (as for a local, `guarded`), and the smart casts of the branch read `_t1` (`typeOperator`: an implicit cast of the same stable read to the narrowed type). Stability is Kotlin's: only the reads Kotlin smart-casts (IR `IMPLICIT_CAST` of that read) take the bound value; an explicit cast in the source stays. `when (h.last) { is Text -> h.last.start }`: the subject temporary holds the stable read, so its `PropertySubject` is narrowed with the type switch binding (`switch _t1 := _t1.(type) { case *Text: ... _t1.Start`).
- Deviations from ticket/spec (+ ADR link): none. `smart_cast_if_else.viaReceiver` has an `else` that only returns, which P-243 flattens: the pin is the no-else form, `if _t1, _t2 := h.Last.(*Text); _t2 { if _t1.Start == start { if !_t1.Soft() {` (one `if` per conjunct, as a local gets there); the one-condition form is pinned in `smart_cast_property_subject.withElse`.
- Findings / open questions added to docs/open-questions.md: none. Q881 closed (moved to docs/close_questions.md).
- Verification: `goldenTest -Pcase=smart_cast_property_subject` (new: with else, without, else-if, `when`, a member reading `last` of `this`, negative `var` and open property keeping `rt.Is` + `rt.As`) PASS; `-Pcase=smart_cast_if_else` PASS with the `viaReceiver` pin updated (comment in the `.kt` too); the 90-golden batch of P-377 PASS (only `smart_cast_if_else` changed for P-378). `:compiler:backend:test` green.
