# P-875 · Initialisers of companions and objects that throw or give `Unit`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.6 |
| Depends on | P-857 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
An initialiser runs when Kotlin runs it, or the program is refused.

## Scope
- in: `companion object { val z: Int = error("no") }` runs at program start, so that a `catch` at the first use never sees it
- in: `fun stop(): Nothing` as the initialiser of a companion or top-level property: internal error
- in: `object O { val b = println("x") }`: "type `Unit` has no Go type"
- in: `class C { val m = mutableListOf(object : R { .. }) }` is refused

## Acceptance criteria
- [x] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-857, P-862 and P-859 (2026-12-31), older than that work.

## Completion note

- Date: 2027-01-01
- One predicate decides when a companion starts, `companionRunsAtFirstUse`; `GoNames.isLazyCompanion`, a second copy, is gone. New in it: an initialiser that may throw (`InitialiserFailures`). What is not known to be harmless counts as what may throw. ADR-0017, amendment P-875.
- `CompanionStarts` (new pass, before `IntrinsicLowering`) asks once and keeps the answer, because later passes change the form of the initialisers.
- An index that is always inside an array of a constant size is harmless, so that lookup tables stay package variables (`fixed_size_array_table` keeps its Go).
- `stop()` of a function that never returns: a statement in the initialiser of a companion, class, object or top-level property, and in `fun f(): Int = stop()`, which was an internal error too.
- Properties of the type `Unit` are `struct{}`; the initialiser is a statement where the property stands.
- `mutableListOf(object : R { .. })` as a public property: the call is made with the element type of the property (`WiderClassArguments.holdsObject`).
- First use: `ExceptionInInitializerError` with the exception as `cause`, later `NoClassDefFoundError`, as on the JVM. Difference: the later error has no `cause` (Q1505).
- Goldens `companion_init_throws`, `companion_init_kinds`, `companion_init_index`, `companion_init_harmless`, `companion_init_library`, `init_nothing_call`, `init_nothing_top`, `unit_properties`, `object_in_mutable_list`, `object_in_mutable_list_unsupported`. No golden with a companion changed its Go, nor did nine projects of the showcase.
- Known limits: `mutableListOf(object : R { .. }).apply { .. }` is refused with the way out; `xs.first()`, `xs.take(2)` or a constant index into a list or text make a companion lazy although they may be harmless; top-level properties run at program start as before.
- Found: P-879, P-880 (the companion of a superclass starts too late), Q1505, Q1506.
- Deviations: the docs site (Definition of Done 5) is left to the coordinator.
- Verification: P-874 and P-875 together. `compare-jvm.sh`, normal and `--prod`: the JVM output is the `.out` of each golden that runs (`init_nothing_top` ends before `main`: its `.panic` was written by hand). Goldens through the runner: 178 related cases (every one with a companion, a `Lazy`, an `object`, a function that returns `Nothing`) and 172 with `Unit`, `TODO()` or a collection of objects: all pass but the two that are changed on purpose; the 14 new ones also with `--prod`. `:compiler:backend:test`, `:compiler:frontend-bridge:test`, `:compiler:driver:test`, `:stdlib:checkStdlib`, `launcherCheck`: pass. `rt`: `gofmt`, `go vet`, `go test ./...` clean. Not run: the full `goldenTest` and `goldenProdTest`, `check`, `e2eTest`, `releaseDryRun`.
