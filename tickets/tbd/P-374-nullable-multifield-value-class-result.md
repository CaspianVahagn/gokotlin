# P-374 · A nullable multi-field value class result is an `rt.Opt[T]` that is copied twice per use (goktmark profile)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, from P-368; P-348 / P-349 follow-up) |
| Depends on | P-368, P-349 |
| Route | major |
| Spec | `docs/research/2026-12-goktmark-cpu-profile.md` (cause 6), ADR-0055 |

## Goal
A function that returns `V?` for a multi-field value class `V` does not cost more than upstream's zero-value `V` result: measure, then choose `(V, bool)` results, or keep `rt.Opt` where it is as cheap.

## Scope
- in: result of a function or interface method of type `V?` (`ParseContext.lastOpenedBlock(): Block?`), the use sites `b.IsNull()` / `b.Value().f` (each `Value()` is a copy of the 32-byte struct); P-349 did the same for `Pair` results.
- out: nullable fields and locals of `V?` (stay `rt.Opt`); `@Throws` results (P-363).

## Current Go
```kotlin
value class Block(val node: Node, val id: Int)
class Ctx { private val blocks = ArrayList<Block>()
    fun last(): Block? { val l = blocks.size; if (l != 0) return blocks[l - 1]; return null } }
fun useLast(r: Reg): Int { val b = r.last(); return if (b != null) b.id + b.node.hashCode() else 0 }
```
```go
func (c *Ctx) Last() rt.Opt[Block] {
	l := len(*c.blocks)
	if l != 0 { return rt.Some((*c.blocks)[l-1]) }
	return rt.None[Block]()
}
func UseLast(r Reg) int {
	b := r.Last()
	if !b.IsNull() { _t1 := b.Value().Id; _t2 := b.Value().Node ... }
```

## Wished Go
```go
func (c *Ctx) Last() (Block, bool) { ... return (*c.blocks)[l-1], true ... return Block{}, false }
b, ok := r.Last(); if ok { b.Id ... }
```

## Expected gain
goktmark: `ParseContext.lastOpenedBlock` flat 2.0 % of the `_data.md` CPU (0.22 s of 11.2 s; upstream's `LastOpenedBlock` does not reach the top 40), 0.9 % on README `-gfm`; its callers (`openBlocks`, `parseBlocks`) add the `IsNull` / `Value()` copies. Expect 1 to 1.5 % on `_data.md`, 0.5 % on README; uncertain: measure `(Block, bool)` by hand in a scratch copy before the change.

## Acceptance criteria
- [ ] golden `value_class_nullable_result` (interface method, function, `?:`, `!!`, `?.` on the result), Go as wished.
- [ ] goktmark `-bench` allocs/op unchanged, `LastOpenedBlock` below 0.5 % in a profile.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
If the hand measurement shows no gain, close as won't fix in `CHANGELOG.md`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
