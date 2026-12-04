# P-47 · Remaining Go conversions and error identity (split from P-26, Q160 Q162)

| Field | Value |
|---|---|
| Stage / WP | S5 (plan), post-POC |
| Depends on | P-19 (done) |
| Route | scout (a table of shapes, each independent) |
| Spec | docs/open-questions.md Q160 Q162; docs/adr/0025 items 3 and 4; goldens `go_multi_results`, `go_error_identity`; `GoCalls.convertedTuple` |

## Goal
The shapes that are `!` (a diagnostic) today get a conversion each, or a deliberate, documented diagnostic; `===` of two reads of one Go `error` is true.

## Scope
- in (one commit per shape, each with a golden): arrays (`[4]byte` as `ByteArray`/`List` copy, decide in the first shape); a function value that returns an `error` (`func() error` as `() -> Unit` that throws) or two results; `*int32` (a pointer to a primitive, `Pointer`-style or `Ref`); an opaque type held by value (`time.Time` of an unbound package, needs `bind.extra` P-03 or becomes bound by depth 2); the `fResult` of several converted results
- in: Q162 `===` of an `error` value: cache the wrapper in the Go error (decision 1)
- out: struct type arguments and constraints (P-26); open classes (P-46)

## Acceptance criteria
- [x] each shape: a golden and its row removed from the "Not yet" list of `docs/dialect.md` (line 1538), or kept there with the reason
- [x] `go_error_identity` extended: `io.EOF === io.EOF` per decision 1
- [x] Q160 Q162 dispositioned; Definition of Done (CLAUDE.md) satisfied

## Open decisions (owner)

**Owner decisions 2026-12-03:** #1 = (a) `===` of two reads of one Go error stays false, documented (use `==`); Q162 closed by design. #2 = (a) `[N]byte` and primitive arrays copied (`ByteArray` / `List`), other arrays keep the diagnostic.
| # | Question | Options | Recommendation + reason |
|---|---|---|---|
| 1 | `===` of two reads of one Go `error` (Q162) | (a) keep false and document ("use `==`", already true); (b) a registry keyed by the error value (`sync.Map`, keeps every error alive, non-comparable errors cannot be keys); (c) the wrapper type stores the error and a canonical wrapper per **comparable** error value via a weak map | (a): `==` already works (`GoErrorBase.Equals`); the cost of (b)/(c) is a leak or a weak-reference table for an identity nobody needs. Close Q162 as "by design" |
| 2 | Arrays (`[N]T`) | (a) copy to `List<T>` on the way in, array value on the way out; (b) `Array<T>` of the dialect if it has fixed arrays; (c) keep the diagnostic | (a) for `[N]byte` and primitives only, the rest (c): arrays are rare in APIs (`sha256.Sum256` is the common case: `[32]byte` as `ByteArray`) |

## Completion note (2026-12-04)

Per shape (one golden each):
1. **Arrays** (`go_arrays`): `[N]byte` and arrays of primitives that need no conversion are `List<T>` copies; tokens `bytes[N]` / `arr[N]` (TypeMapper `arrayToken`). Result: `func() []int8 { _t1 := f(); return rt.Int8s(_t1[:]) }()`; parameter: `[N]byte(rt.Bytes(list))` (Go's slice-to-array conversion: a shorter list panics, a longer one is cut; the brief said "differs", Go only panics when shorter). Other arrays keep `Array<T>` and `!`. The `arr[N]` path (non-byte) has no real API in the stdlib to build a golden on; it shares the code of `bytes[N]` and is covered by reading only.
2. **Function values** (`go_func_values`): the `fn:` token takes `;`-separated result tokens and `bytes` as a result; two or three results are `Pair` / `Triple` in both directions (`funcResults` helper in GoCalls). Real APIs: `sync.OnceValues` (two results) and `regexp.ReplaceAllFunc` (`[]byte` in and out). A function returning `error` was done in P-65/P-76.
3. **`*int32`** (`go_unsupported_pointer`): kept as a diagnostic with a precise reason (token `!*int32`); `Int?` is a `*int`, Kotlin has no variable address; use `atomic.Int32`.
4. **Opaque type by value**: moot with P-19 (`os.FileInfo.modTime()` works, golden `go_opaque_value`); the residual case (token `!?pkg.Name`) is reported with advice (`bind.extra`). No golden for the residual case (needs a package two levels beyond the transitive depth).
5. **`fResult` of several converted results** (`go_result_tuple`, `bufio.Reader.readLineResult`): `convertedTuple` serves both forms, new `rt.ResultFailureOf`.
6. **Q162**: closed by design (owner decision 1). Deviation: `===` on a `GoError?` is already a compile-time diagnostic ("identity comparison === ... only references of classes and interfaces of the user's code"), so a golden cannot show `false`; `go_error_identity_ref` (`.err`) shows the diagnostic next to `==`, and docs/dialect.md says so. `go_error_identity` is unchanged.

Docs: dialect.md (Calling Go bullets, "Not yet" list trimmed), ADR-0009 amendment, Q160 Q162 resolved. `DATA_REVISION` unchanged (the bind JSON is the same). No `go_unsupported` expectation changed (it tests a class type argument).

Verification: `./gradlew build`, goldenTest per case, `(cd rt && gofmt -l . && go vet ./... && go test ./...)`, `./gradlew ideStubs`, `./gradlew check`: see the scout report.

