# S5-09 · `@GoTag` + e2e/json

| Field | Value |
|---|---|
| Stage / WP | S5.5 (plan) |
| Depends on | S5-07, S3-02 |
| Route | drone |
| Spec | docs/spec/06-go-interop.md#kotlin-class-implementing-a-go-interface (@GoTag), #stub-mapping; docs/spec/07-test-harness-and-cli.md#constraints |

## Goal
Add `@GoTag` so Kotlin data classes can be marshalled through `encoding/json`.

## Scope
- in: `annotation class GoTag(val value: String)` in stdlib; applied to properties (also constructor properties); emitted as Go struct tag with proper quoting: ``Name string `json:"name"` ``
- in: exported Go field names derived from Kotlin properties for tagged data classes (fields must be exported for encoding/json)
- in: e2e `tests/e2e/json`: marshal and unmarshal a data class, round trip, `omitempty` tag
- out: general export naming (S6); `@GoName`

## Deliverables
- stdlib `GoTag` annotation + struct emission change
- `tests/golden/gotag.kt` (+ `.out`, `.go`)
- `tests/e2e/json/` (new): Kotlin project + expected output

## Acceptance criteria
- [ ] Golden `gotag`: generated struct has the exact tag string
- [ ] e2e `json` passes via the e2e runner (see S5-10 for command): marshal output equals expected JSON, unmarshal fills data class
- [ ] Unexported-field case (private property with tag) yields a warning diagnostic
- [ ] `./gradlew goldenTest` passes
- [ ] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Pitfalls: tag strings need backtick vs quote handling when the tag contains a backtick; data class `copy`/`componentN` must not break JSON; nested data classes and `List<T>` fields; nullable -> pointer/omitempty; json passes pointers (`json.unmarshal(bytes, ptr(obj))` or helper).
- Annotation retention: needs an FIR annotation read in the backend.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
