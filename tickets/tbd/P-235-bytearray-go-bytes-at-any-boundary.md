# P-235 · A `ByteArray` given to Go as `any` (or `ptr(bytes)`) is a `[]int8`: `database/sql`, `encoding/json`, `fmt` see the wrong type (GK-073)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | — |
| Route | major |
| Spec | ADR-0009 P-166 amendment (`[]byte` is `ByteArray`, Go `[]int8`), `rt.Erase` (P-219), `rt.Bytes` / `rt.Int8s`, `docs/dialect.md` Bytes paragraph |

## Goal
Go libraries that take `any` see a `ByteArray` as `[]byte`: `tx.exec(sql, bytes)`, `rows.scan(ptr(ct))` with `var ct = ByteArray(0)`, `json.marshal(listOf(bytes))` (base64 string, not `[[120]]`), `sprintf("%T", bytes)` is `[]uint8`.

## Scope
- in: the upcast of a `ByteArray` (and `ByteArray?`) to `Any` / `Any?` / a Go interface: reinterpret the slice as `[]byte` (same memory: `unsafe.Slice((*byte)(unsafe.Pointer(unsafe.SliceData(s))), len(s))`, no copy) in `rt`; `ptr(byteArray)` as `*[]byte` (`(*[]byte)(unsafe.Pointer(p))`, same header layout) so a Go `Scan` that assigns the slice is seen by Kotlin; the way back (`x as ByteArray`, `is ByteArray`, a `when` type switch on an `Any` that holds a `[]byte`) accepts the Go `[]byte` and gives the `[]int8` view. Elements of collections: `List<ByteArray>` given as `Any` / to `json.marshal` (decide: element-wise view via `rt.Erase` of the list, or documented limitation + Q row).
- out: changing the Go representation of `ByteArray` itself (stays `[]int8`, P-166).

## Acceptance criteria
- [ ] ADR-0009 amendment (P-235) records the rule: `ByteArray` is `[]int8` in Kotlin code and `[]byte` wherever it becomes `any`/an interface, plus the reverse direction; `docs/dialect.md` Bytes paragraph + docs site updated (CLAUDE.md DoD 5)
- [ ] golden/e2e: `sprintf("%T", b)` with `b: Any = bytes` prints `[]uint8`; `json.marshal(bytes as Any)` is `"eA=="`; a `ByteArray` round trip through an `Any` (`val a: Any = b; (a as ByteArray)[0]`, `a is ByteArray`) is right
- [ ] e2e (the `gin_sqlite` case or a new small one with modernc sqlite): a BLOB written with `exec(.., bytes)` and read with `scan(ptr(ct))` round-trips
- [ ] `unsafe` use confined to two small `rt` functions with table-driven tests; `go vet` clean
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Silently wrong at runtime (verified on master: `%T` prints `[]int8`, `json.marshal(listOf("x".toByteArray()))` prints `[[120]]`). genki works around it with hex in SQL. Highest priority of this wave.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
