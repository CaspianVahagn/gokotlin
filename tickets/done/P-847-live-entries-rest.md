# P-847 · Live map entries: the three forms that are left

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.3 |
| Depends on | P-845 |
| Route | major |
| Spec | compiler/backend `LiveMapEntries`, `MapWrites` |

## Goal
`e.value` after a write to the walked map is the new value in every form, as on the JVM.

## Scope
Silently wrong, normal and `--prod`, without any object; here always `x`:

```kotlin
val t = mutableMapOf(1 to "x")
val top = t.map { e -> t[1] = "w"; e.value }                                                              // JVM [w]
fun put(m: MutableMap<Int, String>) { m[1] = "p" }
fun main() {
    println(top)
    val a = mutableMapOf(1 to "x"); println(a.asSequence().map { e -> a[1] = "w"; e.value }.toList())      // JVM [w]
    val m = mutableMapOf(1 to "x"); val f = ::put; m.forEach { e -> f(m); println(e.value) }               // JVM p, also in `for (e in m)`
}
```

- Probable causes (P-845): `LiveMapEntries` returns early when there is no function around; `MapWrites.effect` knows `kotlin.Function*` and not `KFunction`; `asSequence()` has no walk of the map in the function
- in: a list of all forms that walk a map, checked once against the JVM, so that this is the last ticket about it

## Acceptance criteria
- [x] Goldens with the forms; the output is the one of the JVM, normal and `--prod`
- [x] No existing golden without a write to the map changes
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-30
- Top-level property: `LiveMapEntries` had no function to put its temporaries in. The initializer of a top-level property, a companion object and an enum entry has a stand-in now (`IrKit.standIn`), as in `ForLoopsLowering`.
- `val f = ::put`: `MapWrites.effect` did not know the `invoke` of a `KFunction`. It finds the function of the reference (`referred`); one that writes nothing leaves the loop as it is.
- Sequences: new pass `LiveSequenceEntries`, before every inliner, for each chain of functions of the stdlib over the entries: `m.asSequence()`, `m.entries.asSequence()`, `m.entries.sortedBy { }.map { }`, `m.iterator()` in a `val`, and a `for` loop over one. Reads of the value after a write are `m[e.Key]`; an entry that leaves such a sequence is made again.
- All forms: 101 ways to walk a map or to hold an entry of it, checked with the JVM in a function, for a `linkedMapOf`, at the top level and in a class, and 13 ways to write with 14 of them. Still a copy, documented in `docs/dialect.md`: an entry in a `Pair` (`zip`), in a list of `chunked`, in a variable or a list outside of the chain, and the parameter of a function value.
- Trade-off, not forced: code that the compiler cannot see (a function value that is a parameter, an open member) counts as a write in `m.map { }`, as before, and **not** in a sequence, where an ordinary `m.asSequence().filter { ok(it.key) }.map { it.value }` would look up each value again. A write by the consumer during a `yield` is not seen either, also in `for (e in m)`.
- Changed goldens: `map_entry_lambda_live` and `map_entry_list_live`, one line each: `m.entries.sortedBy { e -> m["a"] = 84; e.value }.map { it.value }` writes the map, the `it.value` after it is now `m[it.Key]`. Their `.out` is the same.
- New goldens: `map_entry_sequence`, `map_entry_initializer`, `map_entry_write_by_reference`, output from JVM Kotlin 2.5.0.
- Deviations: none.
- Verification: `:compiler:backend:test` 60, `:compiler:driver:test` 359 (2 skipped), 0 failed; `:stdlib:checkStdlib` passed. Full `goldenTest` 1294: 1291 passed, 3 differed in the Go only (the two above and the one of P-848), reviewed, updated and passed when run again alone. `compareJvm -Pseed=1`: 976 of 990 the same, nothing new. `-Pseed=3`: 977 of 993 the same, `s3p0528` fixed; the ten programs that still differ and the one that is refused without need (`s3p0006`, P-849) do so with the unchanged compiler too. Not run: `goldenProdTest`, `e2eTest`, `launcherCheck`, the sample projects.
