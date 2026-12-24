# P-484 · **Silently wrong.** Stdlib functions accept arguments that Kotlin rejects

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening; owner rule 2026-12-24: fixed before 0.19.0-alpha) |
| Depends on | P-474, P-479 |
| Route | scout |
| Spec | docs/dialect.md; ADR-0059 (where Go has no rule, Kotlin's contract holds) |

## Goal
A stdlib function with an argument outside its contract throws the exception Kotlin throws, or the difference is documented because Go has a rule.

## Evidence (Q1210)
`listOf(1, 2).take(-1)` is `[]`, `"ab".padStart(-1)` is `ab`; Kotlin throws `IllegalArgumentException`. `"a".repeat(-1)` throws a `RuntimeException` instead of an `IllegalArgumentException`.

## Scope
- in: every function of `stdlib/src/kotlin` that takes a count, size, index, step, range or limit (`take`, `takeLast`, `drop`, `dropLast`, `chunked`, `windowed`, `repeat`, `padStart`, `padEnd`, `step`, `split(limit)`, `joinToString(limit)`, `substring`, `slice`, `subList`, `random`, `elementAt`, `first` / `last` / `single` / `max` / `reduce` of empty ones, `toInt(radix)`, `toString(radix)`, `digitToChar`, ...), for lists, arrays, strings and sequences: a table of edge arguments (negative, 0, size, size + 1, empty receiver, reversed bounds), result or exception class in JVM Kotlin and here
- in: fix each difference; a constant argument inside the contract gets no check, a computed one a single short check
- in: the message as Kotlin's where that is free
- out: what `docs/dialect.md` documents as a deliberate difference (byte offsets of strings, ADR-0020); list these rows as such

## Acceptance criteria
- [x] the table is in the ticket, without an unexplained difference
- [x] goldens with the output of JVM Kotlin
- [x] no new check in the generated Go of the five demo projects where the argument is a constant or already checked; differences listed
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-24. Table built with a generated program (482 computed cases, 314 constant cases, each one call in a `try`), run with JVM Kotlin 2.4.21 and with gokotlin and compared.
"Before" is the state at the start of the ticket; every row not listed gave the same result already.

| Function (List, Array, primitive arrays, String, Sequence, ...) | Edge argument | JVM Kotlin | Before | Now |
|---|---|---|---|---|
| `take`, `drop`, `takeLast`, `dropLast` (list, array, string, fused chain) | -1 | IAE "Requested element / character count -1 is less than zero." | a list / string | as JVM |
| the same of a `Sequence` | -1 | IAE | IAE | unchanged |
| the same | 0, size, size + 1 | | same | unchanged |
| `chunked` (list) | 0 | IAE "size 0 must be greater than zero." | **endless loop** | as JVM |
| `chunked`, `windowed` | -1, `windowed(0)` | IAE | IOOBE / `[[], [], []]` | as JVM |
| `repeat` | -1 | IAE "Count 'n' must be non-negative, but was -1." | `RuntimeException` | as JVM |
| `padStart`, `padEnd` | -1 | IAE "Desired length -1 is less than zero." | the string | as JVM |
| `List(n)`, `MutableList(n)`, `ArrayList(n)` | -1 | IAE "Illegal Capacity: -1" | `RuntimeException` | as JVM |
| `HashSet(n)`, `HashMap(n)` | -1 | IAE "Illegal initial capacity: -1" | an empty set / map | as JVM |
| `subList`, `copyOfRange`, `decodeToString(from, to)` | `from > to` | IAE | IOOBE | as JVM |
| the same | a bound outside | IOOBE | IOOBE | unchanged (Go's message) |
| `fill` | `from > to`; `from == to` outside | IAE; IOOBE | nothing happens | as JVM |
| `fill` | `to > size` | IOOBE | IOOBE after writing elements | IOOBE before the first write |
| `toDouble`, `toFloat`, `...OrNull` | `" 1.5 "`, `"1.5f"`, `"2D"`, `"-NaN"` | the number | error / null | as JVM |
| the same | `"inf"`, `"nan"`, `"infinity"`, `"1_0"`, `"0x_1p0"` | error / null | a number | as JVM |
| `substring`, `slice`, `get`, `set`, `removeAt`, `add(i, x)`, `elementAt`, `copyInto` | -1, size, size + 1, reversed | IOOBE | IOOBE | unchanged (Go's message) |
| `first`, `last`, `single`, `reduce`, `max`, `min`, `maxBy`, `maxOf`, `component1..5`, `getValue` | empty receiver / none / two matches | NoSuchElement, IAE, Unsupported, IOOBE | the same class | unchanged |
| `toInt(radix)`, `toString(radix)`, `...OrNull(radix)` | radix 1, 37 | IAE | IAE | unchanged |
| `setLength` | -1 | IOOBE | IOOBE | unchanged |
| `step` (value ranges) | 0, -1 | IAE "Step must be positive" | IAE | unchanged; in a `for` loop a constant one is a diagnostic, a computed one is not supported (diagnostic) |

Documented differences (`docs/dialect.md`, "Argument checks of the stdlib"): `decodeToString(size + 1)` is `IndexOutOfBoundsException` (JVM: IAE), `Int` is 64 bit (`1e30.toInt()`), byte offsets (ADR-0020), Go's message of a Go panic,
`IntArray(-1)` / `arrayOfNulls(-1)` / `copyOf(-1)` are `IllegalArgumentException` (JVM: `NegativeArraySizeException`), integer parsing takes ASCII digits only, messages of
`max()` / `min()` of an empty collection and of `first()` / `last()` of an empty array. Not covered: `joinToString` has no `limit`, `split` no `limit`, no `random`,
`digitToChar` or `Char(code)` in the stdlib; `kotlinx.coroutines` (`Flow.take`, channel capacity) was out of scope.

Found on the way: `println(listOf(1).getOrNull(-1))` did not compile ("declared and not used"); `getOrNull` is now written as `if (index >= 0 && index < size)`,
which also gives shorter Go for a constant index.

Implementation: rt/args.go (one short check per contract; `padStart` / `padEnd` and the parsing inside `rt/strutil`), `gokotlin.internal.check*`. The stdlib's inline
functions call their check themselves; for the intrinsics `subList`, `copyOfRange`, `decodeToString(from, to)` and `repeat` `IntrinsicLowering.argumentCheck` writes it
(arguments into temporaries in Kotlin's order, then the check, then the unchanged Go of the call). `IntrinsicLowering.provenCheck` (replaces `provenRange`) leaves out a
check that constants prove (`GoConstants.of`, followed through a `val`); `CollectionChainFusion` checks a computed `take(n)` before its loop (and drops the `max(.., 0)` of the capacity).

Changed goldens: eight old cases passed a negative count that was accepted before; they pass 0 now (same output). `constant_expressions.out`: `copyOfRange(2, 1)` is an
`IllegalArgumentException` now, as on the JVM. All other golden diffs are the checks, their temporaries and `//line` columns.

Five demo projects (copies, before / after): build, `go vet`, `gofmt`, `gokt test` green; parity goktmark 2168 outputs and nats-gokt 25 sessions identical, gokt-mqqt 31 same / 6 documented / 0 different, gokt-realword identical but for the git commit info of its version endpoint (the copy has no .git).
New checks in their Go: realword 1 (`placeholders(n)`), goktmark 9 (`"    ".repeat(level)`, `decodeToString(0, i)`), nats-gokt 3 (`connz` `offset` / `limit`, which the caller
has already coerced to `>= 0`; a `decodeToString`), gokt-mqqt none, eva 4 (`subList(from, size)`, `"  ".repeat(minOf(depth, 12) - 1)` behind `depth != 0`, one capacity, one `dropLast(1)`
is shorter Go). None is a constant argument.

Verification: `goldenTest` 781 passed; `:compiler:backend:test`, `:compiler:driver:test`, `:cli:test`, `launcherSync`, `launcherCheck` pass; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` pass.
