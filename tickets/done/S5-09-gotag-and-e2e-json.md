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
- [x] Golden `gotag`: generated struct has the exact tag string
- [x] e2e `json` passes via the e2e runner (see S5-10 for command): marshal output equals expected JSON, unmarshal fills data class
- [x] Unexported-field case (private property with tag) yields a warning diagnostic
- [x] `./gradlew goldenTest` passes
- [x] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Pitfalls: tag strings need backtick vs quote handling when the tag contains a backtick; data class `copy`/`componentN` must not break JSON; nested data classes and `List<T>` fields; nullable -> pointer/omitempty; json passes pointers (`json.unmarshal(bytes, ptr(obj))` or helper).
- Annotation retention: needs an FIR annotation read in the backend.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->

## Completion note
- Date: 2026-12-02
- Summary: `stdlib/src/gokotlin/GoTag.kt` (`@Target(PROPERTY)`), read from the IR property in `ClassCodegen` (`goTag`) onto `Field.tag`; warning severity added to `GoktDiagnostic` (`warning = true`, `hasErrors` ignores it, Driver returns warnings with an ok result); golden `gotag` (exact tags incl. a backtick tag), driver unit test for the private-property warning, `tests/e2e/json` (marshal, unmarshal into a data class, round trip, `omitempty`, nested data class, `List` in a plain class). dialect.md section added.
- Deviations from ticket/spec (+ ADR link): the tag of an unexported field is not written (go vet), only warned about; the golden runner cannot assert warnings of a successful compile, so a driver unit test covers it (Q170); a data class cannot hold a `List` yet (Q169).
- Findings / open questions added to docs/open-questions.md: Q169, Q170
- Verification: `./gradlew check :stdlib:checkStdlib`, `:cli:test :cli:installDist`, `./gradlew e2eTest`, `cd rt && gofmt -l . && go vet ./... && go test -race ./...`, `cd bind && go vet ./... && go test ./...`: all green.
