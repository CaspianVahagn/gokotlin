# Decisions for the owner (2026-12-25)

Status: **2, 5-13 and 16 accepted by the owner on 2026-12-25** and written into ADR-0021, 0023, 0029, 0060. **1, 3, 4, 14, 15 (strings) are open**: `strings-model.md`. Nothing is implemented yet. Reports: `adr-collections.md` (C), `adr-sequences.md` (Q), `adr-strings.md` (S).

| # | Question | Recommendation | Changes | Report |
|---|---|---|---|---|
| 1 | Do `take(n)`, `drop(n)`, `dropLast(n)`, ... of a `String` count characters instead of bytes? | yes (breaking for `take(index)` on non-ASCII text) | Q371, ADR-0020 | S A2 |
| 2 | Is `LinkedHashMap` / `linkedMapOf` an ordered type of its own that becomes a `Map` only by `toMap()`? | yes | D14, Q197, Q370 | C A2 |
| 3 | `Regex` with Go's RE2 syntax, no lookaround or back references, an error for patterns that Go reads differently? | yes | new ADR | S A4 |
| 4 | `format` with a constant format only, always a decimal point? | yes | new ADR | S A5 |
| 5 | `sequence { }` as a plain Go iterator without a coroutine? | yes | ADR-0023 | Q A1 |
| 6 | `finally` in a sequence block runs when the consumer stops early (Go's rule, not the JVM's)? | yes | ADR-0023 | Q A3 |
| 7 | Helpers on `SequenceScope` return a `bool` in Go? | yes | ADR-0029 | Q A2 |
| 8 | `iterator { }`, `seq.iterator()`, `asIterable()` of a sequence stay refused for now? | yes | — | Q A4 |
| 9 | `Sequence<Int>` as `Sequence<Any>` by a lazy adapter? | yes, own ticket | ADR-0023 | Q A5 |
| 10 | Correct the `IndexedValue` sentence (`withIndex()` as a value)? | yes, in P-496 | ADR-0023 | Q A6 |
| 11 | A `Set` where an `Iterable` is expected, one copy per walk? | yes | ADR-0021 | C A1 |
| 12 | `ArrayDeque` as a type of its own, not a `MutableList`? | yes | ADR-0004 / new ADR with 2 | C A3 |
| 13 | Collection functions also on a range in a local `val`? | yes | P-440 limit | C A4 |
| 14 | `i` in `s.mapIndexed { i, c -> }` is the byte index (`s[i] == c`)? | yes | ADR-0020 | S A1 |
| 15 | `deleteCharAt(i)` removes the whole character that contains byte `i`; `sb[i] = c` throws inside one? | yes | ADR-0020 | S A3 |
| 16 | `merge`, `compute*`, `removeIf`, `replaceAll` (members of `java.util`) stay out, with a message that names `getOrPut` / `removeAll { }`? | yes | — | C 8 |
