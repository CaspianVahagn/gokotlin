# P-257 · Stdlib gaps hit by the launcher: `String.startsWith(prefix, startIndex)`, `StringBuilder.isNotEmpty()` / `clear()` / `setLength(0)`

| Field | Value |
|---|---|
| Stage / WP | stdlib (dogfooding findings of the native `gokt`) |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md (String, StringBuilder); `stdlib/`; Q615, Q620 |

## Goal
The Kotlin stdlib calls that the launcher (P-251, P-252a) could not use compile to Go: `String.startsWith(prefix: String, startIndex: Int)`, `StringBuilder.isNotEmpty()` / `isEmpty()`, `StringBuilder.clear()` and `StringBuilder.setLength(0)` (Q615).

## Scope
- in: the four functions with Kotlin's semantics on the dialect's byte-indexed strings (`startIndex` is a byte index, ADR-0020); goldens; `docs/dialect.md`; the launcher's stand-ins replaced by them (`startsAt` in `launcher/src/main/kotlin/Json.kt`, the index loop of `whiteFields` in `Resolve.kt`, the new `StringBuilder` per flow list of `GoktYaml.kt`), `launcherSync`.
- out: `setLength(n)` with `n > 0` (not needed so far).

## Acceptance criteria
- [x] golden case with each function (empty builder, after appends, `startsWith` at 0, in the middle, past the end, after a multi-byte character)
- [x] the launcher uses them; `launcherCheck` green
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Found while writing the launcher's JSON reader and go.mod parser (P-252a): the frontend reported `Unresolved reference` for `startsWith(word, i)`, `isNotEmpty` and `clear` on `StringBuilder`. The launcher was written with a substring compare and index loops instead.

## Completion note
- Date: 2026-12-13
- Summary: `String.startsWith(prefix, startIndex)` is the `@GoIntrinsic` `strutil.HasPrefixFrom(s, prefix, start)` (new in `rt/strutil`): `start` is a byte index (ADR-0020), a negative one or one past the end is `false` also for an empty prefix, the end starts only `""` (Kotlin's `regionMatches`). `StringBuilder` gets the members `isEmpty()` / `isNotEmpty()` (`sb.Len() == 0` / `!= 0`), `clear()` (`sb.Reset()`, a statement like `append`) and `setLength(n)` (`strutil.SetLength(sb, n)`: 0 empties, a smaller `n` keeps the first `n` bytes, a larger one pads with zero bytes, a negative one throws `IndexOutOfBoundsException`). Table-driven Go tests `TestHasPrefixFrom`, `TestSetLength`. Golden `stdlib_string_builder_gaps` (startsWith at 0, in the middle, at the end, past the end, negative, empty prefix and receiver, after a multi-byte character and inside one; builders new / after appends / after `clear()` / `setLength(0)` / a builder reused per item / `clear()` on a constructor call; `setLength` shorter, longer, negative). Launcher: `startsAt` removed (`Json.kt` and `SourceScan.kt` call `startsWith(word, i)`), `whiteFields` (`Resolve.kt`) builds each field in one `StringBuilder` with `isNotEmpty()` / `clear()`, the flow-list reader of `GoktYaml.kt` reuses one builder with `setLength(0)`; `launcherSync` regenerated `gokt/`. `docs/dialect.md`: String API table (two rows). Q615, Q620 moved to `docs/close_questions.md`.
- Deviations from ticket/spec (+ ADR link): `setLength(n)` with `n > 0` (out of scope) is implemented too rather than left wrong: one rt function covers every length, so no input compiles to wrong Go. `startsWith(prefix, startIndex)` is an rt call, not `inline`: the inline form needs a copy of the receiver per call (`text := s`; Go rejects a constant slice bound out of range even behind the `&&` guard) and left `_ = text_6` after constant folding of a negative index. `whiteFields` iterates code points now: on invalid UTF-8 a bad byte becomes U+FFFD in the field (the index loop kept the bytes); a `go.mod` is UTF-8 and the JVM reader decodes the same way. No ADR.
- Findings / open questions added to docs/open-questions.md: none.
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=stdlib_string_builder_gaps` -> pass; existing goldens with `startsWith` / `StringBuilder` (`string_builder`, `stringbuilder_chain`, `stdlib_collection_gaps`, `strings`, `string_api_more`, `class_names`, `default_tostring`, `exceptions_basic`, `for_indices_body_ends_in_return`, `set_operations`, ...: 22 cases) -> pass unchanged; `mise exec -- ./gradlew :stdlib:checkStdlib` -> pass; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` -> pass; `mise exec -- ./gradlew launcherSync` -> regenerated; `mise exec -- ./gradlew launcherCheck` -> `check-launcher: OK`. Full gate left to the sentinel.
