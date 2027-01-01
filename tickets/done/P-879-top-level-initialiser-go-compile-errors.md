# P-879 · Top-level initialisers that Go rejects

| Field | Value |
|---|---|
| Stage / WP | S9 |
| Depends on | P-875 |
| Route | major |
| Spec | docs/dialect.md (Top-level properties) |

## Goal
A top-level initialiser that Kotlin compiles gives Go that compiles, or a diagnostic.

## Scope
- in: `val x = "abc".substring(5)` at top level: internal error (`invalid argument: index 5 out of bounds`). Go checks a constant index of a constant string in the declaration of a variable; in a function gokt writes the index through a variable already
- in: `val l: Lazy<Int> = lazy { l.value + 1 }` at top level: internal error (`initialization cycle: L refers to itself`). The same for a lambda that calls itself through a function, a legal and useful program: `val f: (Int) -> Int = { if (it == 0) 0 else 1 + again(it - 1) }` with `fun again(n: Int): Int = f(n)`. The value of a variable in such a cycle can be set in a Go `func init()`, which Go's rule does not look into
- out: the order in which top-level properties are initialised (documented, S1-09)

## Acceptance criteria
- [x] Each program in a golden, compared with JVM Kotlin, normal and `--prod`, or a diagnostic with a way out
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-874 and P-875 (2027-01-01), older than that work.

## Completion note

- Date: 2027-01-01
- New `codegen/StartOrder.kt`, asked before the names are given. `GoReferences` follows Go's rule for the order of package variables on the IR (what an initialiser names, through functions, constructors, objects, `toString`, `equals`) and finds the top-level properties that lead back to themselves. Without one nothing changes.
- Such a property is `var F func(int) int` and a `func init()` that sets it. `StartCode` finds what may read it while the program starts (function values, calls through an interface, callbacks of a library): that is set in an `init()` too, and so is a later property of the file that runs code. If the order of the file does not fit, or several files take part, each property has a `func initF()` and one `init()` calls them.
- An initialiser that really reads itself sees `0`, `false` or `null` as on the JVM. Errors with a way out: the JVM reads a `null` that the type does not allow, two such properties in different files, an enum entry or a test fixture that reads one at program start.
- Constant operations: `IntrinsicLowering` had temporaries for them only inside a function. It now gives the initialiser of a property, a companion, an object and the arguments of an enum entry a function when they need one.
- Goldens `top_level_reads_itself`, `top_level_reads_itself_order`, `top_level_reads_itself_early`, `top_level_reads_itself_packages`, `test_top_level_reads_itself`, `top_level_reads_itself_unsupported`, `top_level_reads_itself_way_out`, `init_constant_operations_top`, `init_constant_operations_companion`, `init_constant_operations_object`.
- Known limits: the errors above also meet a program in which the read stands in a branch that does not run at the start; over several files the order is that of the values, not that of the JVM's file classes (S1-09).
- Deviations: the docs site (Definition of Done 5) is left to the coordinator.
- Verification: P-879 and P-882 together. `compare-jvm.sh`, normal and `--prod`: the JVM output is the `.out` of each new golden that runs (`init_constant_operations_top` ends before `main`: its `.panic` was written by hand). Goldens through the runner: 485 related cases (every one with a top-level property, a companion, an enum or a mutable map), normal and `--prod`: all pass (six are never built with `--prod`); `type_parameter_bounded_value` (pairs keep their own type until they are in the map) and the text of `enums_unsupported` changed on purpose. `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib`, `launcherCheck`: pass. Nine projects of the showcase: the generated Go is unchanged. Not run: the full `goldenTest` and `goldenProdTest`, `check`, `e2eTest`, `releaseDryRun`.
