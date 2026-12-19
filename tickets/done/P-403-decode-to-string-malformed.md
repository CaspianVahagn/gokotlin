# P-403 · decodeToString() of malformed UTF-8 replaces with U+FFFD (Q745)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta: silently wrong, open-questions triage 2026-12-19) |
| Depends on | — |
| Route | scout |
| Spec | row Q745 in docs/open-questions.md; docs/research/2026-12-open-questions-triage.md (class B) |

## Goal
`byteArrayOf(-1, 65).decodeToString() == "\uFFFDA"` is true, as on the JVM (each malformed sequence becomes U+FFFD; Go `strings.ToValidUTF8` semantics differ for runs: check the JVM rule per malformed byte). Today the byte is kept. Also `String(bytes)` / `decodeToString(start, end)` forms; update dialect.md (Bytes).

## Acceptance criteria
- [x] golden reproducing the triage case prints Kotlin's result (repro was `/tmp/triage/r/q745.kt`; copy it into the golden)
- [x] Q745 moved to docs/close_questions.md; CHANGELOG `## Unreleased` / `### Fixed`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-19
- Summary: `rt.ValidUTF8` (valid text returned as it is after `utf8.Valid`, else one U+FFFD per maximal malformed subpart; the JDK counts an encoded surrogate `ED A0 80` as one) behind `rt.DecodeToString`, `decodeToString(from, to)` / `(from)` (`string(rt.ValidUTF8(rt.Bytes(b[a:c])))`, still an allocation-free map read) and, through `rt.DecodeToString`, `String(bytes)` and `List<Byte>.decodeToString()`. Checked against the JDK decoder over 128,740 byte sequences (all sequences of up to 4 bytes from a 17-byte alphabet, plus 40,000 random ones of 5), 0 differences; a table test in `rt/gocall_test.go` pins the cases. `strings.ToValidUTF8` differs (one replacement per run, not per subpart). Deviation: the P-291 rewrite `decodeToString()` of a Go call result to `string(b)` is `string(rt.ValidUTF8(b))` now (5 golden `.go` changed: `list_copy_slices_clone`, `nil_slice_copies`, `nullable_arrays`, `readable_go_polish`, `test_subtest`), for the same JVM parity; one scan more per call. `length` of the result counts bytes (D7), so the golden prints `runeCount()`.
- Deviations from ticket/spec (+ ADR link): none beyond the above
- Findings / open questions added to docs/open-questions.md: none (Q745 moved to docs/close_questions.md)
- Verification: `./gradlew goldenTest -Pcase=decode_to_string_malformed` -> pass; `./gradlew goldenTest` (all cases) -> only the 5 `.go` named above differed, regenerated; `./gradlew :compiler:backend:test` -> pass; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` -> pass

