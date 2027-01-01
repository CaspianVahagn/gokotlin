# P-884 · A class starts before the arguments of its constructor

| Field | Value |
|---|---|
| Stage / WP | S9 |
| Depends on | P-880 |
| Route | major |
| Spec | docs/dialect.md (Objects and companions, Evaluation order), ADR-0017 |

## Goal
`Own(f())` starts the companion of `Own`, then calls `f`, as the JVM does (`new` starts the class before the arguments are evaluated).

## Scope
- in: silently wrong order: `class Own(val n: Int) { companion object { init { println("own") } } }`, `Own(log("arg"))` prints `arg`, `own`; the JVM prints `own`, `arg`. The same for `constructor() : this(log("arg"))`. The start is in the Go constructor, which runs after its arguments
- in: silently wrong value: `show(counter, Own(1).n)` with an `init { counter++ }` in the companion reads `counter` after the companion has run (`1 1`, the JVM `0 1`). `CalleeEffects.compute` does not count what a constructor starts
- in: the same through a superclass (P-880)
- out: arguments without an effect, and classes without a lazy companion: their Go stays as it is

## Acceptance criteria
- [x] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [x] A constructor call whose arguments have no effect keeps its Go
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-880 (2027-01-01), older than that work.

## Completion note

- Date: 2027-01-01
- The pass `ConstructorStarts` puts the trigger of the class (`ownClassInit.Run(initOwnCompanion)`, `lib.StartOwnCompanion()`) in front of a constructor call, as `CompanionValueLowering` does for a companion used as a value, where the program can tell (`startIsSeen`): an argument or a default writes, prints or may fail, or reads what the start writes. The constructors ask the same function for `this(..)` and `super(..)`. Which companion starts is still the one rule `companionRunsAtFirstUse` / `startedSuperclass` (`startedCompanion` in `Evaluation.kt`). ADR-0017, amendment P-884.
- `CalleeEffects` counts the start as part of the constructor call, `Writes` too (templates), so a read in front of the call gets a temporary. Inside of the class and its subclasses it has started already and counts as nothing.
- Found on the way: Kotlin's compiler starts the class after the arguments when one of them holds a `try`, a loop, a jump, a `suspend` call or an inlined lambda. The pass `LateStarts` marks these calls before the inliners; a default is still evaluated after the start.
- The header of a library keeps the private companion of a final class whose constructor is visible and has parameters (its Go names only, ADR-0045).
- Goldens `constructor_start_arguments`, `constructor_start_places`, `constructor_start_inlined`, `constructor_start_reads` (also what keeps its Go), `constructor_start_suspend`, `constructor_start_library` (another package, and against the header). No existing golden changed.
- Cost: one atomic load in front of a constructor call whose arguments have an effect, on top of that in the constructor; nothing for other calls.
- Found, older than this work: a value class and an enum do not start their companion (`V(3)`, a read of `E.A`): an `init` block there runs only when a member of the companion is used.
- Deviations: the docs site (Definition of Done 5) is left to the coordinator. Inner classes are refused by gokt, so there is nothing to order.
- Verification: `compare-jvm.sh`, normal and `--prod`, the same for the programs of the goldens and for 134 forms of an argument. Goldens through the runner: 316 related cases (every one with a companion, and those about initialisation, order, temporaries, headers, libraries, classes, objects, enums and exceptions) pass; `--prod`: 82 cases with a companion pass, 3 skipped (an export case and library mode have no `--prod`), and the 6 new ones pass. `:compiler:backend:test`, `:compiler:frontend-bridge:test`, `:compiler:driver:test`, `launcherCheck`: pass. Not run: the full `goldenTest` and `goldenProdTest`, `check`, `e2eTest`, `releaseDryRun`.
