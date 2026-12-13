# P-273 · Inlined body ending in `if (c) return a else return b` after an early `return` loops for ever (ReturnableBlocks)

| Field | Value |
|---|---|
| Stage / WP | S2-01 follow-up (found in P-248) |
| Depends on | — |
| Route | major |
| Spec | compiler/backend/src/main/kotlin/gokotlin/backend/lower/ReturnableBlocks.kt (`convertBody`, step 4 of the class doc) |

> Verified 2026-12-13 by the sentinel on released v0.7.0-alpha: **silently wrong** (the program never ends).

## Goal
An inline function whose body has a `return` that needs a jump and ends in an `if` / `when` whose every branch returns compiles to a `for { }` without the
`break` at its end: the generated Go never terminates.

## Scope
- in: `ReturnableBlocks.convertBody`: after the `return`s of a trailing `when` became stores (`tail`), the `when` keeps its `Nothing` type, so
  `cannotComplete(body.last())` is true and no `break` follows it. P-248 added `retype` (blocks, `when`s and `try`s on the tail path become `Unit` when they
  can complete) and applies it only when a trailing `try` was rewritten; applying it always is the likely fix.
- out: other shapes of ReturnableBlocks.

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/ReturnableBlocks.kt`
- a golden with the repro below (and the same with `when`)

## Acceptance criteria
- [ ] the repro prints `2`, `3`, `1` and ends; no other golden `.out` changes
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Repro (found 2026-12-13 while testing P-248 with this checkout; the `try`-free path of `tail` is unchanged by P-248, so master 83ae58b has it too by the code):

```kotlin
inline fun pick(a: Boolean, c: Boolean): Int {
    if (a) return 1
    if (c) return 2 else return 3
}
fun p(a: Boolean, c: Boolean): Int = pick(a, c)
fun main() { println(p(false, true)); println(p(false, false)); println(p(true, false)) }
```

Generated Go (never ends for `a == false`):

```go
func P(a bool, c bool) int {
	var _t1 int
	for {
		if a {
			_t1 = 1
			break
		}
		if c {
			_t1 = 2
		} else {
			_t1 = 3
		}
	}
	return _t1
}
```

## Completion note
- Date: 2026-12-13
- Summary: `ReturnableBlocks.convertBody` now applies `retype` to the tail of every converted body (P-248 applied it only after a trailing `try` was
  rewritten): a block / `when` / `try` on the tail path whose ending `return`s became stores and that can complete is `Unit` instead of `Nothing`, so the
  `for { }` of an earlier `return` gets its `break` after it. One that still cannot complete (every branch throws, a non-local `return`, an exhaustive
  `when` whose branches all jump) keeps `Nothing`, so no dead `break` follows it. The same fix removes a second symptom of the shape: without an early
  `return`, the value of such a body inside an expression (`both(c) * 10`) was `struct{}{}` for an `int` (Go vet / build error). New golden
  `inline_returnable_tail`: the repro, `when` with `else`, nested `if` in an `else` (block and `else if`), exhaustive `when` over an enum without `else`, a
  branch that throws, every branch throwing (no `break`), a lambda-taking inline function, a `Unit` body, the value inside an expression, no early `return`.
  No other golden's `.go` or `.out` changed.
- Deviations: none.
- Findings: Q667 (an unread enum-entry argument of an inline function: `unsupported: GetEnumValue`, pre-existing diagnostic).
- Verification (agent, in its copy): `goldenTest -Pcase=inline_returnable_tail` pass; without `-PupdateGolden` pass: `inline`, `inline_nonlocal_return`,
  `inline_discard`, `use`, `use_tail`, `try_tail`, `try_tail_nested`, `result`, `mutex`, `collection_fusion_gate`, `collection_transforms`,
  `concurrent_select`, `inline_member_generic_reified_safe_cast`, `labeled_return`, `labeled_return_nested`, `select_all_cases_return`, `select_jumps`,
  `for_indices_body_ends_in_return`, `inline_constant_conditions`, `inline_noinline`, `readable_noinline_splice`, `expression_body_unit_inline`,
  `return_unit_call`, `try_finally_infinite_loop`, `sync_withlock_readable`, `concurrent_sync`, `channels`, `inline_reified`,
  `inline_member_generic_class`, `collection_fusion_inline`, `value_at_use`.
