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
