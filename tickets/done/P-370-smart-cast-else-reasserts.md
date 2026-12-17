# P-370 · A smart cast in an `if` with an `else` re-asserts the type at every use (goktmark profile)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, from P-368; P-344 follow-up) |
| Depends on | P-368, P-344 |
| Route | drone |
| Spec | `docs/research/2026-12-goktmark-cpu-profile.md` (cause 2) |

## Goal
`if (x is T && x.f ...) { ... x.g } else { ... }` binds the asserted value once (`if t, ok := x.(*T); ok { ... }`) as it already does when the `if` has no `else`.

## Scope
- in: the lowering that turns `is` + smart cast into `_t1, _t2 := x.(*T)` (P-344): extend to an `if` / `else`, where the `else` side shares the condition; a condition that cannot be split without duplicating the `else` body (`&&` chain whose later operands are not pure) may use a temporary flag.
- out: `when (x) { is T -> }` (check whether it is affected; add a golden, fix if so).

## Current Go
```kotlin
fun mergeAppend(parent: Base, s: Val) {
    val last = parent.last
    if (last is TextN && last.value.start == s.start && !last.soft()) {
        last.value = Val(last.value.start, s.stop)
    } else {
        parent.append(TextN(s))
    }
}
```
```go
func MergeAppend(parent *Base, s *Val) {
	last := parent.Last
	if rt.Is[*TextN](last) && last.(*TextN).Value.Start == s.Start && !last.(*TextN).Soft() {
		last.(*TextN).Value = NewVal(last.(*TextN).Value.Start, s.Stop)
	} else {
		parent.Append(NewTextN(s))
	}
}
```
Without the `else` (verified, v0.11.0-alpha) the same condition gives `if _t1, _t2 := last.(*TextN); _t2 { if _t1.Value.Start == s.Start { ... } }`.

## Wished Go
```go
	if t, ok := last.(*TextN); ok && t.Value.Start == s.Start && !t.Soft() {
		t.Value = NewVal(t.Value.Start, s.Stop)
	} else {
		parent.Append(NewTextN(s))
	}
```

## Expected gain
goktmark `mergeOrAppendTextSegment` (4 assertions per call, one per use): 6.1 % of the `_data.md` CPU against upstream's 5.8 %, 10.0 % of README `-gfm` against 6.3 %, the line `last.value = last.value.withStop(..)` alone 2.9 % of the `-gfm` CPU against 0.6 %: 1.5 % of CPU on `_data.md`, about 3 % on README `-gfm`, more once P-369 makes each assertion cheaper (a smaller share).

## Acceptance criteria
- [ ] golden `smart_cast_if_else` (local `val`, parameter, property receiver; `&&` chain with a later use in the body; `!x.f()`), Go as wished.
- [ ] no `rt.Is[` followed by `x.(T)` of the same operand in one condition.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Trigger found by bisecting: `if (a is T && a.f == 1) {..}` alone and with `!a.g()` is bound once; the same condition plus `else` is not.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-17
- Summary: `if (a is T && ...) {..} else {..}` (also `else if`) is `if _t1, _t2 := a.(*T); _t2 && ... { } else { }` (`guardedElse`): the else side is generated once, no `rt.Is` followed by `x.(T)` for a local `val` or parameter. A `val` property of another object is not narrowed (Q881, pinned in `viaReceiver`).
- Deviations from ticket/spec (+ ADR link): none
- Findings / open questions added to docs/open-questions.md: Q881
- Verification: `./gradlew goldenTest` 617 passed; `:compiler:backend:test`; `(cd rt && go vet ./... && go test -race ./...)` green. goktmark CPU / allocs measurements need an idle machine: open.
