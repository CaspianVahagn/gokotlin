# Open-questions triage before beta (2026-12-19)

Scope: all 360 rows of `docs/open-questions.md` at d780c8a8. Method: the record first (Disposition, `tickets/done/`, `CHANGELOG.md`, `docs/close_questions.md`, goldens), then a reproduction with the tree's CLI for rows that could be silently wrong or whose status the record did not decide. Repros are in `/tmp/triage/r/` (project `/tmp/triage/proj`, runner `/tmp/triage/run.sh`).

## Summary

| Class | Rows | Action |
|---|---|---|
| A resolved | 16 | 13 moved to `close_questions.md` with evidence; 3 (Q612, Q820, Q843) were in both files, removed from the open file |
| B silently wrong today | 6 | kept, Disposition `open: silently wrong (triage 2026-12-19, repro ...)` |
| C by design / documented / won't fix candidates | 21 | kept, not closed; owner decides (list below) |
| D still open, valid | 317 | kept; 12 dispositions rewritten (dead ticket or repro result); 22 rows (some of them class C) tagged as pre-beta shape / syntax candidates |

Open file now has 344 rows, close file 504. No Q number is in both files.

Honest limit: the 317 D rows (and the C rows) were classified from the record, not each reproduced. Reproduced today: Q196, Q209 / Q827, Q437, Q486, Q497, Q520, Q589, Q606 / Q610 / Q646 / Q778 / Q519 / Q592 / Q593 / Q664 (one file), Q214 / Q270 / Q274 (one file), Q499, Q672 / Q674, Q745, Q797, Q803, Q808, Q822, Q841. Rows added today (Q930 and higher) were only checked for class B (none found by the record; Q981 / Q985 / Q990 / Q991 are design rows).

## Class A: resolved (moved)

| Q | Evidence |
|---|---|
| Q162 | CHANGELOG Won't fix row (owner 2026-12-03, P-47), goldens `go_error_identity`, `go_error_identity_ref` |
| Q222 | the row records the answers of the `v0.2.0-alpha.1` JitPack build (S8-10 note) |
| Q437 | golden `is_type_unrelated`; the discarded `a as Int;` compiles and throws `ClassCastException` today (`/tmp/triage/r/m.kt`) |
| Q486 | `/tmp/triage/r/q486.kt` equals Kotlin (`dflt`, `dflt`, `true`, `true`); P-140, golden `generic_map_lookup_elvis` |
| Q672, Q674 | goldens `vararg_eval_order`, `list_read_eval_order`; CHANGELOG P-274 / P-275; `/tmp/triage/r/q672.kt` |
| Q685 | row already `resolved` (P-279, e2e `sql_dsl`) |
| Q686 | golden `sql_dsl` writes `defer rows.Close()` (P-291) |
| Q696 | golden `inline_vararg_fresh_spread` writes `c.Env = append(os.Environ(), ...)` (P-308) |
| Q723, Q851, Q900, Q901 | rows already `accepted` / `closed by measurement` / `none needed` / `none`; the close file's header says such rows belong there. Q723 is really by design (class C); the owner may move it back |
| Q612, Q820, Q843 | duplicates: already closed rows (P-249, P-351, P-355); removed from the open file |

## Class B: silently wrong today (become tickets before beta)

| Q | Repro | Expected (Kotlin) | Actual |
|---|---|---|---|
| Q497 | `/tmp/triage/r/q497.kt` | `sortDescending()` of `[1.0, NaN, 3.0, 2.0]` is `[NaN, 3.0, 2.0, 1.0]`; `sort()` and `sortedBy { it }` put NaN last; `maxOrNull()` is NaN | `sortDescending()` leaves the list unsorted (`[1.0, NaN, 3.0, 2.0]`); `sort()` `[NaN, 1.0, 2.0, 3.0]`; `sortedBy` `[1.0, NaN, 3.0]`; `maxOrNull()` 3.0 |
| Q745 | `/tmp/triage/r/q745.kt` | `byteArrayOf(-1, 65).decodeToString() == "\uFFFDA"` true | false (malformed byte kept; owner decision pending in the row) |
| Q822 | `/tmp/triage/r/q822.kt` | `same<List<Int>?>(null, emptyList())` (generic `a == b`) false | true |
| Q827 (with Q209 (2)) | `/tmp/triage/r/q827.kt` | `(1.0 / 0.0).toByte()` is -1 (and a large `Double.toShort()` goes through `Int`) | 0, plain Go `int8(d)` / `int16(d)` of a static `Double`; the `Number` form is right |
| Q797 | `/tmp/triage/r/q797.kt` | `sprintf("read: %v", io.EOF)` is `read: EOF` | `read: GoError: EOF`; `%w` prints `%!w(*rt.GoErrorBase=&{...})` |
| Q841 | `/tmp/triage/r/q841.kt` | a failed `net.Dial` caught as `Exception`: `e is NetError` true (Go meaning; a design call between Go and Kotlin meaning) | false |

Checked and not wrong: Q209 (1) (`0.1 + 0.2 + 0.3` prints `0.6000000000000001`), Q803 (`===` of two empty arrays is false for `ByteArray`, `IntArray`, `byteArrayOf()`), Q520 (value class over a data class: `contains`, `indexOf`, `==` as Kotlin).

## Class C: by design / documented, owner decides (not closed)

| Q | Reason | Documented |
|---|---|---|
| Q50 | fir2ir folds `const val` reads; a reverse lookup value -> const is ambiguous | row, P-12 note |
| Q588 | ByteArray is `[]int8` where the static type is not ByteArray (reflection, JSON field); also a shape question, see D-breaking | `docs/dialect.md` (Bytes), D3, P-166 |
| Q602 | an error check takes a Go function at its word | ADR-0006 amendment P-246 |
| Q603 | a Go struct pointer decoded from JSON can be nil under a non-null Kotlin type | ADR-0048 |
| Q668 | any Go struct with a pointer-receiver method stays a pointer in an `any` | ADR-0055 P-270 |
| Q688 | `queryFirst` reads `rows.Err()` before `ErrNoRows` | row (by design) |
| Q693 | `go.embed.FS` accepted where `go.io.fs.FS` is expected | row (by design) |
| Q695 | an unqualified `environ()` in a `Cmd` extension is the member | Exec.kt body |
| Q708 | `ptr(v)` of a non-null Go struct lets Go store nil | ADR-0055 amendment P-399, CHANGELOG P-399 row |
| Q715 | an exception thrown by a Kotlin lambda of a Go func type with an `error` result is the returned error | ADR-0038 P-287 amendment; needs a release note |
| Q719, Q720 | `skipDir` / `walk` semantics are `fs.WalkDir`'s | KDoc, dialect |
| Q722 | `queryValueOrNull<T : Any>` of a NULL is a scan error | KDoc, dialect |
| Q726, Q727 | `terminateGracefully` without context, scanner error kills the process | KDoc |
| Q760 | `gen/` holds fixture `.go` files after `gokt test` | ADR-0052 (accepted risk) |
| Q775 | `flag.int(..)!!` before `parse()` reads the default (the same in Go: `*flag.Int`) | none; a warning is a feature request |
| Q791 | an inlined `try` body is copied per call site | `docs/dialect.md` (inline) |
| Q807 | a cast to a generic collection asserts the exact Go type (stricter than JVM, loud not silent) | P-334 |
| Q908, Q909 | library-header rules are by design | ADR-0045 A / B' |

Q723 (accepted, `rt.Subtest` generic) is by design too but was already `accepted` in its row, so it is counted in A.

## Class D rows that change the generated Go shape or the dialect syntax (pre-beta breaking candidates)

Tagged in the Disposition with `changes the generated Go shape or the dialect syntax, better decided before beta`:

- Value / pointer representation: Q790 (Go struct held by value, ADR-0055 section 3 / P-350 in `revisit_refine`), Q845 (class instances are heap structs), Q817 (`val items = ArrayList<T>()` is a `*[]T` field), Q847 (`*T` boxes of `T?` fields), Q708 / Q668 (`ptr` of a Go struct, P-310 parked), Q857 / Q858 / Q859 (P-310 design questions).
- ByteArray as `[]int8` (Q588): a distinct Go type would change every generated signature.
- Exported Go names: Q861 (marker method `IsPlugin_()` collides across packages), Q990 (exported marker methods vs closed world), Q867 (`uRL` vs `url` for an unexported all-caps name), Q903 (nil prologue of a plain exported function), Q316 (`gen/` fixed in generated import paths, no `gokt.yaml` key).
- Readable-Go renames: Q599 (`label_` for a field behind accessors), Q607 (false rename of a constructor parameter), Q705 (parameter renamed instead of the receiver), Q710 (`*new(T)` for `zeroValue<T>()`).
- Dialect syntax: Q801 (`@JvmInline` unresolved, so Kotlin/JVM sources do not compile as written).
- Behaviour notes before beta: Q510 (source break of 0.5.0 for `background()` / `todo()`), Q715 (release note).

## Class D: dead-ticket dispositions normalised

Q196, Q331, Q469 (P-129 is done but did not take them), Q220, Q316 (P-132 done, not taken), Q499 (P-150), Q599 (P-245), Q646 (P-258), Q816 (P-347: dialect.md has no sentence on torn values yet). Q610, Q778 and Q606 were rewritten as partly resolved / ticket to create after the repro `/tmp/triage/r/gaps.kt`: `key in map` and `maxOf(a, b, c)` and `ByteArray.indexOf` compile today; `Set.sortedBy`, `replace(Char, Char)`, `replaceFirstChar`, list destructuring, `orEmpty`, `asReversed`, `containsAll` on a `Set`, `IntArray + IntArray`, primitive-array `map`, `HashMap(16)` and `MutableList.subList(..).clear()` are still frontend errors (clear diagnostics, class D). P-136 / P-310 / P-311 / P-350 / P-383 / P-401 are in `revisit_refine/`, `P-379` in `tbd/`; the other named tickets exist.

Other findings while triaging:

- Q196: an enum entry body with a `val extra = listOf(1, 2).sum()` fails with `call to kotlin.collections.List.iterator has no Go mapping` and three more internal-sounding errors (repro `/tmp/triage/r/q196.kt`); a build failure, not wrong output, but a poor diagnostic.
- Q214 / Q270 / Q274 are still as written: `sequence { }`, `Channel.UNLIMITED` / `CONFLATED`, `flowOf` are diagnostics or unresolved (`/tmp/triage/r/co.kt`).
- Q589 and Q808 fail `go build` (loud, not silent): `len` of a `*[]int8`, `[]int` assigned to `int`.
