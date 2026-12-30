# P-840 · An `object` in a destructuring `forEach` over a map

| Field | Value |
|---|---|
| Stage / WP | S9 |
| Depends on | P-830 |
| Route | major |
| Spec | compiler/backend |

## Goal
An `object` expression can read the names of `m.forEach { (a, b) -> }`.

## Scope
Reproduced with 0.22.1-alpha (JVM: 1, here the internal error `undefined: a`):

```kotlin
interface R { fun read(): Int }
fun main() { mapOf(1 to 2).forEach { (a, b) -> val o = object : R { override fun read(): Int = a }; println(o.read()) } }
```

- These work: `for ((a, b) in m)`, `listOf(1 to 2).forEach { (a, b) -> }`, `m.forEach { e -> ... e.key ... }`
- in: the cause, also for local classes and for the other inlined functions over a map with a destructuring lambda (`map`, `filter`, `any`, `onEach`)

## Acceptance criteria
- [x] Golden with the forms above; the output is the one of the JVM, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-30
- Cause: `LocalObjectLowering` lifts an object to its file, and its captured values stay reads of the variables of the function. Three passes after it replace or drop a variable and changed the reads in the function only: `ReturnableBlocks.entryParts` (the names of a destructuring lambda over a map become the variables of the `range` loop: this ticket), `ForLoopsLowering.parts` (the element of `for (e in m)` and of `withIndex()` taken apart) and `ReturnableBlocks.betaReduce` (the parameter of a `noinline` lambda that is written in place). A fourth, `ForLoopsLowering.keptByFunction`, asked whether a lambda keeps the index of `withIndex()` and did not see objects: silently wrong, `[25, 26, 27]` instead of `[05, 16, 27]`.
- Summary: `AnonymousObjects.madeIn(code)` gives the objects that a piece of code makes, with those that their members make. The four places use it. The other passes that drop a variable drop temporaries only, and a captured temporary is none since P-550. `MapWrites.staleReads` treats the members of an object like a function literal, so `e.value` in an object of `for (e in m)` is live. A temporary that an object captures through this gets a name (`source`, `last`).
- Local classes: one that reads `a` of the function is refused as before, with a message that names the way out (constructor parameters). Lambdas and local functions in the object, nested objects, nested walks and a captured `var` work.
- Golden: `object_map_entry`, `object_loop_element`, output from JVM Kotlin 2.5.0. No existing golden changed: the loops of the programs that compile today are the same.
- Not this ticket, found by it: an object in an inlined lambda (`m.forEach { e -> object .. e.value .. }`) gets the entry as a constructor argument (P-580), a copy, and reads the old value after a write of the map in the lambda. Older than this ticket; in the report.
- Deviations: none.
- Verification: on the final code of P-840 and P-841 together: full `goldenTest` 1274 passed, 1 failed: `coroutines_papercuts` (stdout), whose Go is unchanged and which passed three times when run alone; it expects a launched job to have started after one `yield()`, and P-364 noted the same failure under load. Full `goldenProdTest` 1260 passed, 0 failed, 15 skipped (export and library cases); `:compiler:backend:test` 60, `:compiler:driver:test` 359 (2 skipped), `:compiler:frontend-bridge:test` 98, 0 failed; `:stdlib:checkStdlib` passed; `compareJvm` with seed 1 and 1000 programs: 969 of 990 the same, nothing new. Not run: `e2eTest`, `launcherCheck`, the sample projects, `rt` and `bind` tests (not changed).
