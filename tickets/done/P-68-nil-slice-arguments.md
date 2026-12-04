# P-68 · A Go `[]byte` / slice parameter cannot take `null` (`hash.Hash.Sum(nil)`)

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; found by P-51, the native launcher) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; docs/adr/0033-native-gokt-launcher.md (Consequences: gaps found while writing the front end become tickets) |

## Goal
The Go idiom `h.Sum(nil)` is writable, or the stub offers an overload without the prefix argument.

## Scope
- in: slice parameters of Go functions that Go documents as accepting nil (append-style APIs: `hash.Hash.Sum(b []byte)`, `binary.Append`, `strconv.AppendInt`)
- out: nullable `List` parameters in general

## Deliverables
- `bind/` or the stub generator (an overload without the slice), golden case `go_nil_slice`

## Acceptance criteria
- [ ] `h.sum()` or `h.sum(null)` compiles and the Go passes `nil`
- [ ] `launcher/` uses the feature where it worked around the gap (see Notes), `./gradlew launcherSync` and `launcherCheck` stay green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-51: `hex.encodeToString(h.sum(null))` is `Null cannot be a value of a non-null type 'List<Byte>'`; the launcher passes `listOf()`, which allocates a slice (`rt.Bytes([]int8{})`). Small.

## Completion note
- Date: 2026-12-04
- Summary: First parameter of append-style functions is `List<Byte>?`, `null` is Go `nil`. Golden `go_nil_slice`. Q382.
- Deviations: the criterion "`launcher/` uses the feature" is not done: the brief excluded `launcher/` (follow-up P-73, Q385). Chose nullable parameter, not an overload (an overload of an interface method would force implementers to override both). `launcher/` not changed (P-73).
- Findings / open questions added to docs/open-questions.md: Q380 to Q385. New tickets: P-73 to P-76.
- Verification: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest interopTest`, `(cd bind && go vet ./... && go test ./...)`, `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` green; IDE probe on the new goldens shows no `e: file:` line.
