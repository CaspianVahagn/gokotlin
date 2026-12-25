# P-499 · Changing collections: `removeFirst`, `reverse`, `putAll`, `map += pair`, `merge`, `ArrayDeque`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | P-497 |
| Route | scout |
| Spec | docs/dialect.md; `docs/research/2026-12-stdlib-audit/README.md` |

Decided by the owner on 2026-12-25: ADR-0060.

## Goal
The usual functions of `MutableList`, `MutableSet` and `MutableMap` exist, and `ArrayDeque`.

## Scope
- in: `m += k to v` / `m -= k` on a `val` map (now `'val' cannot be reassigned`), `putAll`, `getOrElse`
- out: `merge`, `compute*`, `replaceAll`, `removeIf` (members of `java.util`): a diagnostic that names `getOrPut`, `removeAll { }` or an assignment (owner)
- in: `MutableIterator.remove()` and `ListIterator`; if a Go slice cannot carry it, a diagnostic that names `removeAll { }`
- in: `ArrayDeque` (MQ-022) as a ring buffer in `rt`, a type of its own (ADR-0060 points 3 and 4)
- stay diagnostics that name the way out (ADR-0004, keys and values are copies): `subList(a, b).clear()`, `removeAll { }` on `keys` / `values` / `entries`, `setValue` of an entry, a live `asReversed()`
- in: `buildSet`, `hashMapOf`
- note: `list.removeFirst()` in a loop is linear per call; the docs point to `ArrayDeque`

## Acceptance criteria
- [ ] The probes below give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [ ] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [ ] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [ ] Docs site pages brought up to date, limits that no longer hold removed, examples run (owner request 2026-12-25): `../gokotlinDocs/src/content/docs/guide/collections.mdx`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Probes that fail with 0.19.0-alpha (46)
```kotlin
mutableListOf(1, 2).apply { addAll(1, listOf(3, 4)) }
mutableListOf(1, 2).apply { addAll(sequenceOf(3)) }
mutableListOf(1, 2).removeFirst()
mutableListOf<Int>().removeFirst()
mutableListOf(1, 2).removeLast()
mutableListOf<Int>().removeFirstOrNull()
mutableListOf(1, 2).removeLastOrNull()
mutableListOf(1, 2, 3).removeAll(listOf(1))
mutableListOf(1, 2, 3).apply { removeIf { it > 1 } }
mutableListOf(3, 1, 2).apply { reverse() }
mutableListOf(3, 1, 2).apply { fill(0) }
mutableListOf(3, 1, 2).apply { replaceAll { it + 1 } }
mutableListOf(1, 2, 3, 4).apply { subList(1, 3).clear() }
mutableListOf(1, 2, 3).asReversed()
mutableListOf(1, 2, 3).apply { val i = iterator(); while (i.hasNext()) if (i.next() == 2) i.remove() }
mutableListOf(1, 2, 3).apply { val i = listIterator(); while (i.hasNext()) { val x = i.next(); i.set(x * 2) } }
ArrayDeque(listOf(1, 2)).apply { addFirst(0); addLast(3) }
ArrayDeque(listOf(1, 2)).removeFirst()
ArrayDeque<Int>().removeLastOrNull()
ArrayDeque(listOf(1, 2)).first()
ArrayDeque(listOf(1, 2))[1]
buildMap { put(1, "a"); putAll(mapOf(2 to "b")) }.size
mutableMapOf(1 to 1).apply { merge(1, 5) { a, b -> a + b } }
mutableMapOf(1 to 1).apply { compute(1) { _, v -> (v ?: 0) + 1 } }
mutableMapOf(1 to 1).computeIfAbsent(2) { 7 }
mutableMapOf(1 to 1).computeIfPresent(1) { _, v -> v + 7 }
mutableMapOf(1 to 1).apply { this += 2 to 2; this -= 1 }
mutableMapOf(1 to 1).apply { putAll(listOf(2 to 2)) }.size
mutableMapOf(1 to 1, 2 to 2).apply { keys.removeAll { it > 1 } }
mutableMapOf(1 to 1, 2 to 2).apply { values.removeAll { it > 1 } }
mutableMapOf(1 to 1, 2 to 2).apply { entries.removeAll { it.value > 1 } }
mutableMapOf(1 to 1, 2 to 2).apply { entries.removeIf { it.value > 1 } }
mutableMapOf(1 to 1).apply { for (e in entries) e.setValue(9) }
mutableMapOf(1 to 1).apply { replaceAll { _, v -> v + 1 } }
hashMapOf(1 to 2)[1]
mutableSetOf(1, 2).addAll(listOf(3))
mutableSetOf(1, 2).removeAll(setOf(1))
mutableSetOf(1, 2).retainAll(setOf(1))
mutableSetOf(1, 2).apply { removeAll { it == 1 } }
buildSet { add(1); add(1) }
mutableSetOf(1).apply { addAll(setOf(2)) }.size
run { val s = mutableSetOf(1); s.addAll(listOf(1)) }
run { val m = mutableMapOf(1 to 2); m += 3 to 4; m.size }
run { val m = mutableMapOf(1 to 2); m -= 1; m.size }
run { val m = mutableMapOf(1 to 2); val it = m.iterator(); it.next().key }
run { val m = mutableMapOf(1 to 2); m.putAll(listOf(3 to 4)); m.size }
```

## Completion note
- Date: 2026-12-25
- Summary: the changing functions of `MutableList`, `MutableSet`, `MutableMap` (`stdlib/src/kotlin/collections/MutableCollections.kt`), `listIterator` / iterator `remove` of a `MutableList` (`rt/cursor.go`), `ArrayDeque` (`ArrayDeque.kt`, `rt/arraydeque.go`, ADR-0060), a hint on the type mismatch of an `ArrayDeque` given as a `List` (`ArrayDequeMismatch.kt`). Goldens `collection_changing`, `array_deque`, `collection_changing_errors`.
- Deviations from ticket/spec: `removeFirst` / `removeLast` of an empty list have the message `List is empty.` (JVM: none); `remove` of the iterator of a set or a map is a diagnostic; `ArrayDeque` throws no `ConcurrentModificationException`, has no `removeAll { }` / `sort()`, and as a map key or set element is compared by identity.
- Findings / open questions added to docs/open-questions.md: none; new ticket P-560 (`MutableList.addAll(set)` is a diagnostic, older than this ticket)
- Verification: 46 probes compared with JVM Kotlin, dev and `--prod`; unit tests, `checkStdlib`, `rt` and the goldens as for P-498. Docs site sources edited, not published.
- Review fixes: `addAll(index, elements)` as a value; `add` / `set` / `addAll` of an `ArrayDeque` and `addAll(array)` of a list have Kotlin's results; `+=` / `-=` of every argument type; a `Sequence` argument is read live, and a walk over a view of a `MutableList` / `ArrayDeque` or over `asSequence()` of a list, deque, set or map ends at the elements it had when it began (`rt/iterator.go`, `rt/arraydeque.go`, `rt/seq.go`, `MutableList.asSequence`). This changes P-215: `hasNext()` of a view's iterator no longer sees a later `add`.
