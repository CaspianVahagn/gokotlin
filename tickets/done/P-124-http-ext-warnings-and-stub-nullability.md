# P-124 · Warning-free `gokotlin.http` and predictable stub nullability

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by koktbench (Q480, Q481) |
| Depends on | — |
| Route | drone (part 1) · scout (part 2) |
| Spec | ADR-0038 (stdlib ext sources), ADR-0009 (binding stubs), Q477 |

## Goal
A project that imports `gokotlin.http.*` builds without warnings from compiler-shipped sources, and the nullability of stub results follows one documented rule.

## Scope
- in (1): remove the 3 unnecessary `!!` in `stdlib/ext/http/Http.kt` (lines ~42, 85, 132); a test that builds every ext source with warnings-as-errors so this cannot regress
- in (2): document the rule that decides `T` vs `T?` for Go results (pointer / interface / constructor), check it against the koktbench list (`sql.Open`, `DB.Query`, `DB.Begin`, `time.LoadLocation`, `http.NewServeMux`, `Client.Get` -> `T?`; `json.NewDecoder`, `httptest.NewServer` -> `T`) and either align them or explain the difference in `docs/dialect.md`
- out: per-function nullability annotations from Go docs (separate idea)

## Acceptance criteria
- [ ] `gokt build` of `tests/e2e/http_dsl` prints no warning from `Http.kt`; the ext-source check is part of `./gradlew check`
- [ ] the nullability rule is in `docs/dialect.md` § Go packages (and the docs site `interop/`), with the examples above
- [ ] Q480 resolved, Q481 resolved or dropped with the documented reason; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-08
- Summary: (1) `stdlib/ext/http/Http.kt`: the three unnecessary `!!` (`newServeMux()` x2, `newEncoder(this)`) are removed; the stubs return non-null. `gokt build --no-cache` of `tests/e2e/http_dsl` prints no warning from `Http.kt`. The `rt.NotNil(...)` they lowered to is gone from `tests/golden/http_dsl`, `http_dsl_server`, `http_dsl_smoke` (goldens regenerated, only those lines changed). (2) `compiler/driver/src/test/kotlin/gokotlin/driver/StdlibExtCheckTest.kt`: the per-extension loop fails on any warning located in a `gokotlin-ext/` file (`extWarnings`), plus a unit test of the filter. Runs in `:stdlib:checkStdlibExt`, which `check` depends on. Checked by a mutation (one `!!` put back: the test fails; file restored). (3) The nullability rule is written in `docs/dialect.md` (§ Go binding stubs, bullet "Nullability of a Go result") and in `../gokotlinDocs/src/content/docs/interop/bindings.mdx` ("Nullability of a Go result"); docs published with `pnpm run publish`.
- Deviations from ticket/spec (+ ADR link): The koktbench list was partly stale: `http.NewServeMux` is `ServeMux` (non-null, P-111 `New...` rule), not `T?`; the docs use the stub as it is. `json.NewDecoder` and `httptest.NewServer` are `T`, `sql.Open`, `DB.Query`, `DB.Begin`, `time.LoadLocation`, `Client.Get` are `T?`, as listed. The binder is not changed. The inconsistency (`regexp.MustCompile` / `text/template.Must` are `T?`, `strings.NewReplacer` / `sync.NewCond` are `T`: the binder reads the `New` name) is post-POC ticket P-127.
- Findings / open questions added to docs/open-questions.md: Q480 resolved (P-124); Q481 resolved as documented rule, inconsistency kept as P-127 (post-POC). Not ticketed: `tests/e2e/http_dsl/src/main/kotlin/app/Main.kt:125` has `!!` on `json.NewDecoder(...)` (a `Decoder`, non-null) and prints a warning; it is the e2e app's own code, outside this ticket, left as is.
- Verification:
  - `mise exec -- ./gradlew build` -> pass
  - `mise exec -- ./gradlew :stdlib:checkStdlibExt` -> pass (6 tests incl. the new warning check); mutation (a `!!` restored) -> fails
  - `gokt build --no-cache` in `tests/e2e/http_dsl` (JVM CLI rebuilt) -> no `Http.kt` warning (remaining: `src/main/kotlin/Main.kt:125`, see above)
  - `./gradlew :tests:runner:e2eTest -Pcase=http_dsl` -> pass (clean rebuild, and once more forced)
  - `./gradlew goldenTest -PupdateGolden -Pcase=http_dsl|http_dsl_server|http_dsl_smoke` -> regenerated, the diff is the removal of `rt.NotNil(...)` only
  - `./gradlew check` -> not green, with failures outside this ticket: `goldenTest` `int_consts`, `int64_semantics`, `toplevel_props` (constants printed by name instead of literal) and `launcherCheck` (`gokt/` out of date: `GOKT_VERSION` vs literal, a constant-emission change), all from the uncommitted `IrToGo.kt` work of the parallel scout (P-122/P-125) that was in the tree while the check ran. The earlier check runs in the same session hit `ZipException` in the driver tests (a jar rewritten by a parallel Gradle run); the rerun had none.
  - `(cd ../gokotlinDocs && NODE_USE_SYSTEM_CA=1 pnpm run publish)` -> pass (63 pages).
