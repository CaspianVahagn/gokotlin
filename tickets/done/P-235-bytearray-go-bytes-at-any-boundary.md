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
- Date: 2026-12-11
- Summary: A ByteArray is the Go `[]byte` view of the same memory wherever it becomes an `any`. In `IrToGo.kt`, `holdsBytes` / `bytesToAny` are applied in `exprAs`, `convertGo`, the type-parameter-to-`any` branch of `intrinsicArg`, `bytes as Any` / `as Any?` / `as? Any` in `typeOperator`, and a ByteArray `when` subject (`switchOperand`). The forms are `rt.Bytes(b)` (`[]byte(s)` for `s.toByteArray()`), `rt.BytesOrNil(n)` for `ByteArray?` (the nil interface for null), `rt.BytesPtr(&b)` for `ptr(b)` (the `*[]byte` of the variable, so `rows.Scan` / `json.Unmarshal` assign it), and `rt.BytesList` / `rt.BytesValues` for a read-only `List<ByteArray>` / `Map<K, ByteArray>` (outer copy, arrays shared). The way back: `ByteArray` is now a target of `is` / `as` / `as?` / `is ByteArray?` / `when` branches / smart casts (it was reported before). A Go assertion or type switch reads `rt.Unbytes(x)`. rt's `Is` / `As` / `AsOrNil` / `AsPtrOrNil` / `IsOrNil` / `AsOpt` / `Widen` fall back to the `[]int8` view of a `[]byte` (`assert[T]`), so an unchecked `a as T` with `T = ByteArray` works. A test or cast of a static `ByteArray` / `ByteArray?` operand is decided statically (`byteArrayOperand`). `rt.collectionOf` reads a `[]byte` as `[]int8`, so `ToString` / `Equals` / `HashCode` match the array. `rt/bytes.go` holds the only `unsafe` code: `view` (behind `Bytes` / `Int8s`, moved from `gocall.go`, capacity now kept) and `BytesPtr`. `GoCalls.bytesOf` is no longer private.
- Deviations from ticket/spec (+ ADR link): None from the ticket. [ADR-0009](../../docs/adr/0009-go-binding-stubs.md) has a P-235 amendment. Typed `[]byte` parameters were already views (`rt.Bytes` never copied) and are unchanged. Collections: a read-only `List<ByteArray>` / `Map<K, ByteArray>` is converted. A `MutableList` / `Array` / nested collection / class field / generic `T` is not, which is documented as Q588 with a sentence in dialect.md. Golden `nil_slice_copies`: an empty `ByteArray.copyOf()` given to `json.marshal` is now `""` (a `[]byte`), not `[]`.
- Findings / open questions added to docs/open-questions.md: Q588 (a ByteArray inside a field, mutable or nested collection, or a generic `T` stays `[]int8`), Q589 (the `T?` result of a generic function with `T = ByteArray` reads `.Ptr()`, a vet error; pre-existing).
- Verification: `(cd rt && go vet ./... && go test ./...)` passed. Goldens `bytearray_any_boundary` (new) and `nil_slice_copies` (updated) pass. All 137 affected goldens pass in one runner pass over a copy of those cases: every case whose `.kt` or `.err` names ByteArray / `toByteArray` / `ptr(`, or whose `.go` uses `rt.Bytes` / `rt.Int8s` / `rt.Erase` / `rt.Is` / `rt.As*` / `rt.Widen`, including the two above. `./gradlew :compiler:backend:test` passed. `./gradlew :cli:installDist e2eTest -Pcase=gin_sqlite` passed with the new `TestBlobRoundTrip`. `e2eTest -Pcase=` passed for `http_dsl`, `embedded_resources`, `io_writer`, `go_binder_gaps` and `json`. `./gradlew launcherSync` left `gokt/` unchanged.
