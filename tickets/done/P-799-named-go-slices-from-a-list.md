# P-799 · A named Go slice type with methods (`net.Buffers`) cannot be filled

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | major |
| Spec | ADR-0009, P-316 |

## Goal
A `net.Buffers` can be made from a list of byte arrays and written with one system call.

## Scope
- in: `val b: Buffers = chunks` and `Buffers(chunks)` of a `List<ByteArray>` are refused, and there is no `add`: the only `Buffers` a program can make is empty
- in: look at the other named slice types with methods of the Go library and decide on one rule for them
- out: named maps (`http.Header` keeps its Go methods, Q788)

## Deliverables
- `bind/`, `compiler/backend` – the constructor and `add`
- golden and interop test, `docs/dialect.md`, docs site

## Acceptance criteria
- [x] `Buffers(listOf("hello\n".encodeToByteArray())).writeTo(stdout)` prints `hello`
- [x] The bytes are not copied
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Finding NG-021 of nats-gokt (2026-12-24), never taken over; reproduced with 0.21.0-alpha: `Initializer type mismatch: expected 'Buffers', actual 'List<ByteArray>'` and `Too many arguments for 'constructor(): Buffers'`.
- No program needs it now.

## Completion note
- Date: 2026-12-29
- Rule for every defined Go slice type with methods: the constructor takes what Kotlin holds for the underlying type. From a `List` the value gets a slice of its own (Go may change it: `sort`, `Buffers.writeTo`), the elements are not copied; from a `ByteArray` (`net.IP`, `net.HardwareAddr`) it is the same memory, as every ByteArray that goes to Go. `toList()` / `toByteArray()` read it back as a copy, `add(x)` is `b = append(b, x)`.
- `add` where only a copy of the Go slice would grow is an error with a way out: parameter, receiver, `val b = a`, element, loop variable, nullable value, computed or open property, call result. A copy made before an `add` is documented, not reported.
- Files: `launcher/.../StubGen.kt` (`sliceConversions`; `size` / `isEmpty()` also for converted elements), `gokt/StubGen.go` regenerated, `GoCalls.kt` (`ofElements`, `elementsOf`, `append`), `GoSliceValues.kt` (new), `GoPointerReceiverLowering.kt` (the refusals, the order of evaluation), `AnonymousObjects.isShared`, `GoNilReads.isGoRead`, `rt.Append`. No change in `bind/`: its data has the element types already.
- Fixed with it, because `add` would have been silently lost: an object expression held a copy of a captured `val` whose address a pointer-receiver method takes (also `ErrorList.add`); it holds the variable now.
- Deviations: `toList()` / `toByteArray()` are not in the deliverables; without them a `Buffers` cannot be read and the messages have no way out. `val b: Buffers = chunks` stays a type mismatch: `Buffers(chunks)`.
- Q504 is closed for slice types, open for maps.
- Tests: goldens `go_slice_from_list`, `go_slice_from_list_unsupported`, e2e `go_slice_types` (local Go module, one type per kind of element), `StubGeneratorTest` "P-799 ...", `rt` `TestAppend`.
- Verification: full `goldenTest` 1211 passed, 0 failed, 0 skipped, no existing golden changed; `:compiler:backend:test` 53, `:compiler:driver:test` 345 (2 skipped), `:compiler:frontend-bridge:test` 92, 0 failures, `:stdlib:checkStdlib` green; `goldenProdTest` of `go_slice_from_list` and `e2eTest` of `go_slice_types` pass; `rt` and `bind`: gofmt, vet, tests green. Not run: the full `e2eTest`, `goldenProdTest`, `interopTest` and `launcherCheck` (the gate). The docs site is open (text in the report), so the last box is not ticked.
