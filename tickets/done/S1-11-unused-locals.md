# S1-11 · Unused locals and parameters compile in Go

| Field | Value |
|---|---|
| Stage / WP | S1 (found in S1-01/S1-02 review) |
| Depends on | S1-02 |
| Route | drone |
| Spec | docs/spec/01-pipeline.md#constraints, docs/spec/03-core-language.md#constraints |

## Goal
A Kotlin local that is never read (legal in Kotlin, warning only) produces Go that still compiles.

## Scope
- in: `val`/`var` locals never read → keep the declaration and add `_ = x` right after it, or emit `_ = <init>` when the initializer has side effects and the name is unused (choose; document in dialect.md)
- in: locals only written, never read (`var x = 0; x = 1`) → same treatment
- in: destructuring/loop variables that are unused → `_` in Go where the syntax allows (`for _, x := range`)
- out: unused imports (printer/ImportRegistry already only imports used packages); unused parameters (legal in Go)

## Deliverables
- usage analysis in the backend (IR pass or IrToGo post-pass over the function body)
- `tests/golden/unused_locals.kt` + `.out` + `.go` (new)

## Acceptance criteria
- [ ] `fun main() { val a = 1; var b = 2; b = 3; val c = sideEffect(); println("ok") }` compiles, prints `ok`, and `sideEffect()` still runs once
- [ ] no `_ = x` emitted for locals that are read (existing goldens unchanged)
- [ ] `_t<n>` temporaries are never affected (they are always used, S1-02)
- [ ] `./gradlew goldenTest` green incl. new case
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Go rule: a declared-and-not-used *local* is a compile error; package vars and params are fine
- a variable read only inside a closure counts as used (Go agrees)

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `IrToGo` collects the variables read anywhere in a function body (`IrGetValue`) and emits `_ = x` right after the declaration of every user local that is never read (the declaration and its initializer stay, so `val c = sideEffect()` runs once). The synthetic statement carries the declaration's position. Compiler temporaries `_t<n>` and loop induction variables are not touched; `x++` / `x += n` count as reads (Go accepts them as a use, checked with go 1.27). Golden `unused_locals`, unit test `only never-read locals get a blank assignment`, dialect.md section "Unused locals".
- Deviations from ticket/spec (+ ADR link): none. Choice documented: keep the declaration plus `_ = x` (not `_ = <init>`). Unused loop variables need no `_` because the counting loop header uses them.
- Findings / open questions added to docs/open-questions.md: none
- Verification: `./gradlew check` -> 15 passed, 1 skipped; existing goldens have no new `_ =` lines.
