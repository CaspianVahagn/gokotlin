# P-127 · Go results of `Must…`-style functions: nullability by signature, not by name

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by P-124 (Q481) |
| Depends on | P-124 |
| Route | scout |
| Spec | ADR-0009 (binding stubs), ADR-0009 amendment for P-111 (fluent builders, `New…` constructors), `docs/dialect.md` § Go binding stubs (rule "Nullability of a Go result") |

## Goal
A Go function that returns one pointer to a struct, with no `error` and no `nil` in its doc, is non-null in the stub whatever its name, so `regexp.MustCompile(s)` needs no `!!` like `strings.NewReplacer(...)`.

## Scope
- in: `PackageStub.isConstructor` (and the Kotlin side of `regexp.MustCompile`, `MustCompilePOSIX`, `text/template.Must`) decide non-null by the signature: one result `*T` of the package, no `error`, doc without `nil`; a binder test with the two pairs of P-124
- in: the dialect rule (`docs/dialect.md`, "Nullability of a Go result"), the examples table, the open-questions row Q481
- out: per-function nullability annotations taken from Go docs (separate idea); a `Must…` function whose doc does not say it never returns nil keeps `T?` (the rule is a heuristic: a doc with `nil` wins)

## Deliverables
- `compiler/driver/src/main/kotlin/gokotlin/driver/stubgen/PackageStub.kt` (`isConstructor`): the `New` prefix test replaced by the signature test, if the decision is taken
- `compiler/driver/src/test/...` (stub test next to the existing stubgen tests): `regexp.MustCompile` and `strings.NewReplacer` have the same nullability
- `docs/dialect.md` and `../gokotlinDocs/src/content/docs/interop/` updated with the new rule

## Acceptance criteria
- [x] Decision recorded first: either the signature rule (this ticket) or the name rule stays and the examples stay documented; an ADR if the rule changes (ADR-0009 amendment)
- [x] `regexp.MustCompile`, `text/template.Must`, `strings.NewReplacer`, `sync.NewCond`, `bufio.NewReader` have the nullability that the rule gives, and a golden or e2e project uses one of them without `!!` (`tests/e2e`)
- [x] `os.NewFile` stays `File?` (its doc says nil for an invalid fd)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-124 with `gokt-bind` on `regexp`, `strings`, `sync`, `bufio`, `os`, `text/template`: `mustCompile(str: String): Regexp?` next to `newReplacer(vararg oldnew: String): Replacer`.
- A name-only rule is a heuristic. The signature rule could change the stubs of many packages (every single-pointer `func(...) *T` without `error` that is not `New…`), so measure the diff of the stubs of the e2e projects before and after.
- `regexp.Compile` (`(*Regexp, error)`) stays `Regexp?` under either rule: the `error` result is the reason for the `nil`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-08
- Summary: the stub generator decides the non-null `*T` result by signature, not by the `New` prefix: a function of the package whose only result is a pointer to one of its structs, with no `error` and no `nil` in its doc, is `T` (`PackageStub.isConstructor`). `regexp.MustCompile`, `text/template.Must`, `strings.NewReplacer`, `sync.NewCond`, `bufio.NewReader` are `T`; `regexp.Compile` (error result) and `os.NewFile` (doc says nil) stay `T?`. Measured on the stubs of the 17 e2e projects before and after: 36 changed signature lines in 6 projects, 14 distinct functions (`exec.Command`, `exec.CommandContext`, `time.FixedZone`, `log.Default`, `url.User`, `url.UserPassword`, `gin.Default`, `sql.OpenDB`, `gin.CreateTestContextOnly`, bubbletea `DefaultOptions` / `DefaultTabStops` / `GetParser`, `bpf.LsfJump` / `LsfStmt`). 28 `!!` that the compiler now reported as unnecessary were removed from the e2e sources and 8 from the launcher sources (`gokt/` regenerated). Binding cache `DATA_REVISION` 9.
- Deviations from ticket/spec (+ ADR link): ADR-0009 amendment (P-127) records the decision, the measurement and the risk; the P-111 rule (b) is replaced. The golden `Go` output did not change (the rule only affects stubs; goldens that call a now-non-null function had no `!!`).
- Findings / open questions added to docs/open-questions.md: Q481 row updated (inconsistency closed).
- Verification: `StubGeneratorTest` (new test `P-127 a single pointer result ...`, and `a pointer parameter, result and field are nullable` now uses a doc with nil), e2e `go_fluent_builders` (`regexp.mustCompile(...)` and a local `MustBuilder` without `!!`), `./gradlew build`, `e2eTest`, `check` green (see the scout report).
