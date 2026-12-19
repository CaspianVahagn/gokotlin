# P-421 · Explicit raw conversion `ByteArray.toGoString()` (Go's `string(b)`, no UTF-8 replacement)

| Field | Value |
|---|---|
| Stage / WP | stdlib, owner 2026-12-19 (explicit opt-in, like P-417) |
| Depends on | P-403 |
| Route | drone |
| Spec | docs/dialect.md (Strings / Bytes, `decodeToString`); P-403 |

## Goal
Code ported from Go that relies on `string(b)` keeping malformed bytes (goldmark's `URLEscape` via `url.QueryEscape(string(v[i:stop]))`) can say so: `b.toGoString()` / `b.toGoString(from, to)` is Go's `string(b)` (bytes as they are, no scan), while `decodeToString()` stays Kotlin's (U+FFFD, P-403). Found when goktmark's `escapesAgreeWithUpstream` test failed on 0.14.0.

## Scope
- in: `ByteArray.toGoString()` and `toGoString(startIndex, endIndex)` in `gokotlin.text` (needs an import; name final unless the owner says otherwise), as `@GoIntrinsic` or inline so the Go is `string(rt.Bytes(b))` / `string(rt.Bytes(b[from:to]))` (no copy of the slice beyond Go's string conversion; bounds checked like `decodeToString(from, to)`); KDoc stating the difference; also `String.toGoBytes()` only if trivially symmetric (else out).
- out: changing `decodeToString` (stays Kotlin's).

## Acceptance criteria
- [ ] golden `bytes_to_go_string`: malformed input (`0xE3 0x81 0x41`) keeps its bytes with `toGoString` (checked via `.toByteArray()` round trip / `len`), `decodeToString` gives U+FFFD; generated Go is `string(...)` without `rt.ValidUTF8`
- [ ] dialect.md + docs-site page (strings) mention it; CHANGELOG `### New`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-19)

- Added `ByteArray.toGoString()`, `toGoString(startIndex, endIndex)`, `toGoString(startIndex)` in `stdlib/src/kotlin/Array.kt`, right after the `decodeToString` declarations, in package `kotlin` (no import; the ticket's `gokotlin.text` placement was replaced per the brief). Intrinsics: `string(rt.Bytes(x))`, `string(rt.Bytes(x[a:b]))`, `string(rt.Bytes(x[a:]))`. No `rt.ValidUTF8`. KDoc states the difference from `decodeToString` (P-403).
- `IrToGo.kt` `discarded()`: a template's `string(x)` call (intrinsics are calls, not `Conversion` nodes) and the `rt.Bytes(x)` view are stripped when the value is discarded, so a discarded `toGoString()` leaves no statement. This also covers a discarded `decodeToString(from, to)`, which had the same gap.
- Golden `tests/golden/bytes_to_go_string/` (`.kt`, `.go`, `.out`): malformed bytes kept (3 bytes, `contentEquals`), `decodeToString` gives `"\uFFFDA"`, the three range forms, a valid UTF-8 input with the same text in both forms, a discarded call.
- Docs: `docs/dialect.md` one sentence after the P-403 `decodeToString` text; `CHANGELOG.md` `## Unreleased` / `### New` entry. Docs site not touched (owner's).
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=bytes_to_go_string` pass; `-Pcase=decode_to_string_malformed` pass; `gofmt -l tests/golden/bytes_to_go_string` empty; `go vet` on the generated program clean.
