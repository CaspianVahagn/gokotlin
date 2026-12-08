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
- [ ] Decision recorded first: either the signature rule (this ticket) or the name rule stays and the examples stay documented; an ADR if the rule changes (ADR-0009 amendment)
- [ ] `regexp.MustCompile`, `text/template.Must`, `strings.NewReplacer`, `sync.NewCond`, `bufio.NewReader` have the nullability that the rule gives, and a golden or e2e project uses one of them without `!!` (`tests/e2e`)
- [ ] `os.NewFile` stays `File?` (its doc says nil for an invalid fd)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-124 with `gokt-bind` on `regexp`, `strings`, `sync`, `bufio`, `os`, `text/template`: `mustCompile(str: String): Regexp?` next to `newReplacer(vararg oldnew: String): Replacer`.
- A name-only rule is a heuristic. The signature rule could change the stubs of many packages (every single-pointer `func(...) *T` without `error` that is not `New…`), so measure the diff of the stubs of the e2e projects before and after.
- `regexp.Compile` (`(*Regexp, error)`) stays `Regexp?` under either rule: the `error` result is the reason for the `nil`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
