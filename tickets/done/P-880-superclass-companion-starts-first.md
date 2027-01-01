# P-880 · The companion of a superclass starts first

| Field | Value |
|---|---|
| Stage / WP | S9 |
| Depends on | P-875 |
| Route | major |
| Spec | docs/dialect.md (Objects and companions), ADR-0017 |

## Goal
The first use of a class starts the companions of its superclasses before its own, as the JVM does.

## Scope
- in: silently wrong order: `open class Base { companion object { init { println("base") } } }`, `class Sub : Base() { companion object { init { println("sub") } } }`, `Sub()` prints `sub`, `base`; the JVM prints `base`, `sub`. The constructor of `Sub` runs the companion of `Sub` first, the base constructor that of `Base`
- in: a read of a companion property of `Sub` alone, which on the JVM starts `Base` too, and a base companion that throws
- out: interfaces: the JVM starts one only for a default member

## Acceptance criteria
- [x] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [x] A class whose superclass has no lazy companion keeps its Go
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-875 (2027-01-01), older than that work (the same with 0.22.5-alpha).

## Completion note

- Date: 2027-01-01
- One rule as before: `companionRunsAtFirstUse` is also true when a superclass starts (`startedSuperclass` in `Evaluation.kt`) and the companion has something that Kotlin uses through the class (a property that is no constant, a function, an interface). `initSubCompanion` begins with the start of the nearest such superclass, which starts those above it. ADR-0017, amendment P-880.
- A class without such a companion: the constructor of the superclass starts it, or the constructor of the subclass in front of arguments that have an effect (`class Sub : Base(load())`). `Sub` as a statement starts the superclass too.
- Superclasses of another package or of a library: `lib.StartBaseCompanion()` (P-654). The header of a library keeps the private companion of a class that can have subclasses, without its members, so that its start is known.
- A base companion that throws: `ExceptionInInitializerError`, then `Could not initialize class Sub`, as on the JVM.
- Goldens `superclass_companion_starts`, `superclass_companion_throws`, `superclass_companion_cycle`, `superclass_companion_uses`, `superclass_companion_library`; `HeaderLibraryRoundTripTest` has a case in library mode (`the companion of a superclass in a library starts before that of the subclass`). No existing golden changed.
- Cost: a harmless companion property of a class whose superclass starts is an accessor now (one atomic load); nothing else is added to a path that runs more than once, but for the constructor of a class without a companion whose superclass arguments have an effect (one atomic load).
- Known limits, in `docs/dialect.md`: a subclass without a companion, or with constants only, names the superclass in the later `NoClassDefFoundError`; a superclass that reads the companion of the subclass while that one starts sees zero values where the JVM throws a `NullPointerException`; an `object` is there for the initialisers of its superclass where the JVM gives null.
- Found, older than this work: the arguments of a constructor call run before the class starts (`Own(f())`, `this(f())`); a value read before a constructor call in the same argument list is read after the companion of that class has run.
- Deviations: the docs site (Definition of Done 5) is left to the coordinator.
- Verification: `compare-jvm.sh`, normal and `--prod`, for the programs of the goldens and for 120 pairs of superclass and subclass (20 initialisers, 6 uses): the same but for the limits above. Goldens through the runner: 332 related cases (every one with a companion, a `ClassInit`, an open, abstract or sealed class, a header) and 110 with `--prod`: pass, 3 skipped (library mode has no `--prod`). `:compiler:backend:test`, `:compiler:frontend-bridge:test`, `:compiler:driver:test`, `launcherCheck`: pass. Not run: the full `goldenTest` and `goldenProdTest`, `check`, `e2eTest`, `releaseDryRun`.
