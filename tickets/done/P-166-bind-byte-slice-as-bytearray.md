# P-166 · Bind Go `[]byte` as `ByteArray` (GK-036)

| Field | Value |
|---|---|
| Stage / WP | binder stubs, genki findings 2026-12-10 |
| Depends on | P-154, P-160 (same `TypeMapper` code) |
| Route | scout |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-036"; `docs/dialect.md` "Bytes" (P-151, S5-07); ADR-0009; owner decision 2026-12-10 |

## Goal
A Go `[]byte` parameter / result / field is `ByteArray` in the stub (same Go type `[]int8` either way, no conversion added), so `unmarshal(line.toByteArray(), env)`, `w.write(s.toByteArray())` and `String(marshal(x))` / `marshal(x).decodeToString()` work with plain Kotlin.

## Scope
- in: `TypeMapper.slice` (and arrays `[N]byte`, func values with `[]byte`, `[][]byte`, `Result` twins); field position (`MutableList<Byte>` today) -> `ByteArray`.
- in: keep the `List<Byte>` helpers (`bytes()`, `List<Byte>.decodeToString()`, `asList()`, `toByteArray()`) working; add whatever `ByteArray` equivalents are missing so the documented idioms compile.
- in: ADR-0009 amendment (or new ADR), `docs/dialect.md` (lines ~88, 1629, 1668, 1699-1705), docs site `interop/` + `reference/agents.md`; migration note for users (code that typed bindings as `List<Byte>` breaks).
- in: regenerate binding goldens; fix e2e projects, launcher, tests.

## Acceptance criteria
- [x] StubGeneratorTest / binding golden pins `[]byte` -> `ByteArray` in parameter, result, field and func-value positions
- [x] golden/e2e: `json.unmarshal(s.toByteArray(), v)`, `String(json.marshal(x))`, `w.write(s.toByteArray())` build and run
- [x] `./gradlew goldenTest e2eTest launcherCheck` green; Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-10
- Summary: `TypeMapper.slice` / the `array` mapping (`compiler/driver/.../stubgen/TypeMapper.kt`) bind a Go `[]byte` and `[N]byte` as `ByteArray` in every position: parameter, result, `fResult` twin, field (it was `MutableList<Byte>`), package variable, function value, `[][]byte` (`List<ByteArray>`), `iter.Seq[[]byte]` (`Sequence<ByteArray>`). The conversion tokens and the generated Go are unchanged (`ByteArray` and `List<Byte>` are both `[]int8`). The generated Go gets simpler: `decodeToString()` of a Go result no longer needs `slices.Clone`, and `s.toByteArray()` as an argument is `[]byte(s)`. This needed three more changes. (1) Nullable arrays (`ByteArray?` of `Result<ByteArray>.getOrNull()` and of an append-style parameter) are the Go slice with `nil` as `null` (`backend/TypeMapper.isNullableArray`, `isNilable`, `rt.ToStringNull` for printing in `IrToGo`; ADR-0019 amendment). (2) `ByteIterator` gets `hasNext` / `next`, so `for (b in bytes)` compiles (`for _, b := range bytes`). (3) `ByteArray.reversedArray()` is added. The `List<Byte>` helpers are unchanged, and `ByteArray` is a builtin name for the type-parameter escaping. Migrated: 29 golden cases, the e2e projects `go_binder_gaps`, `embedded_resources`, `io_writer`, `json` and `http_dsl`, the launcher (Fs, Http, Init, Jdks, Doctor, GradleTasks, ArchiveTest; `gokt/` regenerated) and `GoCallsTest`. New goldens: `go_bytes_bytearray` (`json.unmarshal(s.toByteArray(), p)`, `String(json.marshal(p))`, `w.write(s.toByteArray())`, read into a buffer, a field read and write, a callback, `[32]byte`, `[][]byte`, `iter.Seq[[]byte]`, a for loop, the `List<Byte>` helpers) and `nullable_arrays`. Docs: ADR-0009 amendment with a migration note, ADR-0019 amendment, `docs/dialect.md` (Bytes, unsigned integers, arrays, function values, twins, the io.Writer example, nullable arrays), and on the docs site `interop/calling-go` (with migration), `interop/bindings`, `interop/go-interfaces`, `interop/struct-tags`, `interop/embedding-files`, `guide/strings`, `guide/null-safety`, `decisions/go-interop`, `decisions/nullability`, `reference/agents`.
- Deviations from ticket/spec (+ ADR link): nullable arrays, `ByteIterator.hasNext/next` and `reversedArray()` were not named in the ticket. They are the "ByteArray equivalents" without which code that compiled with `List<Byte>` (`getOrNull() ?: return null`, `for (b in p)`, the documented `replaceAllFunc` callback) no longer compiles ([ADR-0009](../../docs/adr/0009-go-binding-stubs.md), P-166 amendment; [ADR-0019](../../docs/adr/0019-nullable-collections.md) amendment). `String.bytes()` stays a `List<Byte>`.
- Findings / open questions added to docs/open-questions.md: Q507
- Verification: `./gradlew check` green (unit tests, goldenTest 393 passed, interopTest 9 passed, launcherCheck); after the `ByteIterator` change `go_bytes_bytearray` again and the final gate below; `./gradlew e2eTest` 23 passed; `./gradlew -p gradle-plugin test --rerun` green; `:compiler:driver:test :compiler:backend:test :cli:test` green; `launcherSync`. Genki (read-only copy in /tmp): 8 type mismatches plus 1 override in main sources, all `s.bytes()` / `asList()` / `List<Byte>`. After the migration the copy builds (exit 0).
