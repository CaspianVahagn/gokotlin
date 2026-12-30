# P-845 · A map entry that an object reads is live in inlined functions too

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 |
| Depends on | P-840 |
| Route | major |
| Spec | see scope |

## Goal
An `object` in the lambda of a function of a map reads the current value of the entry, as a closure there and an object in a `for` loop (P-840) do.

## Scope
Silently wrong with 0.22.1-alpha, normal and `--prod` (JVM `w`, here `x`):

```kotlin
interface R { fun read(): String }
fun main() {
    val m = mutableMapOf(1 to "x")
    m.forEach { e -> val o = object : R { override fun read() = e.value }; m[1] = "w"; println(o.read()) }
}
```

- `m.entries.forEach`, `map` and `filter` behave the same way. P-580 gives captured values to the object as constructor arguments (`InlinedObjectLowering`, `CapturedValues`), so the object has a copy of the entry
- in: the forms above, nested objects, `e.key`, a removed key, a `(k, v)` destructuring (whose `v` is a copy on the JVM too and must stay one)

## Acceptance criteria
- [x] Golden with the forms; the output is the one of the JVM, normal and `--prod`
- [x] No existing golden without a write to the map changes
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-30
- Cause: P-580 gives an object in an inlined lambda its captured values as constructor arguments, so it had a copy of the entry before `LiveMapEntries` ran, and that pass did not look into the members of an object at all.
- Summary: where the lambda may write the map, `EntryArguments.share` (in `LiveMapEntries.kt`) undoes the argument (`CapturedValues.takeBack`): the object reads the variable of the entry again, as a function literal does. From there on it is the mechanism of P-621 / P-630 / P-840: `MapWrites.staleReads` finds the reads, `LiveMapEntries` (functions of a map and of `m.entries`) and `ForLoopsLowering.parts` (`for (e in m) xs.forEach { object .. }`) make them reads of the map, now in the members of the objects too. A write and a removal inside a member keep the last value (`beforeRemovals`).
- A program that does not write the map gives the same Go: `MapWrites.writesWalked` decides for objects only. It follows the calls of the program's functions and constructors (a `show(o.read())` is no write) and leaves out a map that is made in the lambda or by `filter`. Unknown code (a function value, an open member) counts as a write.
- An object whose own member is used outside of the lambda is one class for all copies of the lambda (P-580). Where it reads an entry that may change it stays in the lambda now, and `InlinedObjectTypes` names the copy. With several copies in one type it is an error with a way out.
- `freeName` and `CapturedTemporaries` (in `LocalObjectLowering.kt`) are code of P-550 and P-840 that a second place needs now, moved.
- Goldens: `object_map_entry_live` (output from JVM Kotlin 2.5.0), `object_map_entry_live_unsupported`, `object_map_entry_shared_unsupported`. No existing golden changed for this ticket.
- Deviations: **Breaking** in one rare form, see the CHANGELOG.
- Not this ticket, wrong before it without any object, in the report: a map function in the initializer of a top-level property, `m.asSequence().map { }`, and a write through a function reference in a variable (`val f = ::put; f(m)`): `e.value` is the old value.
- Verification: on the final code of P-845 and P-846 together: full `goldenTest` 1278 passed, 0 failed; full `goldenProdTest` 1263 passed, 0 failed, 15 skipped; `:compiler:backend:test` 60, 0 failed; `:stdlib:checkStdlib` up to date (no input of it changed). Not run: `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `e2eTest`, `launcherCheck`, `compareJvm`, the sample projects.
