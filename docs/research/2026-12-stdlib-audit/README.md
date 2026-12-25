# Audit of the standard library, 0.19.0-alpha (2026-12-25)

Question: which everyday functions of Kotlin's standard library (lists, strings, maps, sets, sequences, ranges, numbers, arrays) are missing in gokotlin, and do the existing ones behave as on the JVM?

Method: each line of the three probe files is one expression. `audit.py` runs them on JVM Kotlin 2.4.21 and with a `gokt`, and compares the printed result or the exception. The probes are a hand-written selection of common calls, not the full API.

| Probes | Run on the JVM | Same | Rejected | Go does not compile | Other result |
|---|---|---|---|---|---|
| `probes.txt` (common functions) | 955 | 535 | 407 | 2 | 11 |
| `probes-edges.txt` (edge cases) | 314 | 258 | 25 | 2 | 29 |
| `probes-numbers-maps.txt` | 335 | 293 | 26 | 7 | 9 |

"Rejected" is an error with a position, never silent.

## What the 49 other results are
- **Bugs:** a constant `Float` division in an `Any` (`1f / 3`), `lastIndexOf("")` (P-495); the result of `MutableSet.addAll` (P-496).
- **Documented differences:** `Int` has 64 bits; `String` counts bytes (D7); a set and a map print in key order, not in insertion order (D14); a `MutableList` seen as a `List` is a snapshot (Q198); no `ConcurrentModificationException`; `split("")` (Q472).
- **Text or class of an exception** (`IndexOutOfBoundsException` for `StringIndexOutOfBoundsException`, Go's text for a slice out of range).
- **Small, not ticketed:** `"straße".uppercase()` keeps the `ß` (Go has no special casing), `"٣".toIntOrNull()` is null (only ASCII digits).

## Tickets
P-495 (silently wrong), P-496 (Go that does not compile), P-497 (one implementation for every collection type, the base for the others), P-498 reading, P-499 changing, P-500 strings, P-501 `StringBuilder` and `Char`, P-502 comparators, P-503 numbers, random, arrays, P-504 `format` and `Regex`, P-505 `sequence { }`, P-506 ordered maps (owner decision).

Run again after a ticket: `GOKT=<gokt> python3 docs/research/2026-12-stdlib-audit/audit.py docs/research/2026-12-stdlib-audit/probes.txt`
