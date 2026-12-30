# P-841 · Go that crashes the Go compiler

| Field | Value |
|---|---|
| Stage / WP | S9 |
| Depends on | P-830 |
| Route | major |
| Spec | compiler/backend |

## Goal
No program makes `go build` crash with a nil dereference in `ssagen`.

## Scope
Reproduced with 0.22.1-alpha (`cmd/compile/internal/ssagen.(*state).stmt`, `Block.AddEdgeTo`):

```kotlin
fun main() { sequenceOf(1, 2).takeWhile { _ -> listOf<String?>("a").last { y -> true } != null }.forEach { s -> val value = sequenceOf("Zoe", "ab").first(); println(value) } }
```

- in: the smallest Go that crashes the compiler, checked with Go 1.26 and 1.27; which form of ours causes it (labels, a jump out of dead code?), and other Go for it
- in: the small Go program in the ticket, so that the owner can report it to the Go project; no report without being asked

## Acceptance criteria
- [x] Golden with the program; the output is the one of the JVM
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-30
- Cause: a bug of Go. `cmd/compile/internal/rangefunc.computeBranchNext` maps each label of a function to the range-over-func loop it stands in, by its name alone, and walks into function literals, whose labels are other ones. With two labels of one name the `break` in the loop body looks up the wrong one, becomes a jump out of the loop, and `ssagen` has no target for it. Go 1.27 keeps the first label of a name, Go 1.26 the last one, so each version crashes for the other order. `go vet` accepts both programs. Our Go had `loop:` in the literal of `takeWhile` and in the loop over the sequence.
- The small programs. This one crashes Go 1.27.5 (`go build`; 1.26.0 is fine):

```go
package main

func one(yield func(int) bool) { yield(1) }

func main() {
	_ = func() {
	loop:
		for {
			break loop
		}
	}
	for range one {
	loop:
		for {
			break loop
		}
	}
}
```

  With the literal after the loop it crashes Go 1.26.0, and 1.27.5 is fine. `break` without the label, or another name for one of the labels, is fine in both.
- Summary: `codegen/Labels.kt`: a function literal shares the names of the function around it, so a name is there once (`loop`, `loop2`); also `_sel<n>` of a `select` and `cont`. Nothing else in the Go changes.
- Golden: `label_literal_and_sequence` (both orders, labels of the program, nested literals), output from JVM Kotlin 2.5.0. Its program and the one of this ticket were also built with Go 1.26.0 and run.
- Changed goldens, label numbers only: `collection_empty_and_exits`, `equals_null_in_collections`, `equals_null_in_collections_more`, `list_reading_functions` (functions with two literals that each had a `loop`).
- No report to the Go project is needed: the cause is known there as golang/go#83746 (a label in a function literal inside the loop, another crash message), fixed on master by CL 870503 (PR 83749, 2026-12-09), milestone Go 1.28. `computeBranchNext` does not walk into function literals any more. Checked 2026-12-30: Go 1.27.5 with only that change compiles both programs above, without it the first one crashes. No backport to 1.27 or 1.26 found, so our unique labels stay.
- Deviations: none.
- Verification: on the final code of P-840 and P-841 together: full `goldenTest` 1274 passed, 1 failed: `coroutines_papercuts` (stdout), whose Go is unchanged and which passed three times when run alone; it expects a launched job to have started after one `yield()`, and P-364 noted the same failure under load. Full `goldenProdTest` 1260 passed, 0 failed, 15 skipped (export and library cases); `:compiler:backend:test` 60, `:compiler:driver:test` 359 (2 skipped), `:compiler:frontend-bridge:test` 98, 0 failed; `:stdlib:checkStdlib` passed; `compareJvm` with seed 1 and 1000 programs: 969 of 990 the same, nothing new. Not run: `e2eTest`, `launcherCheck`, the sample projects, `rt` and `bind` tests (not changed).
