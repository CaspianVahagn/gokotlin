# P-241 · Docs: goroutine exceptions, all `select` cases, `doctor` vs `setup`, the test-binary child process pattern, caches under `HOME`, documented limitations (GK-054, GK-066, GK-068, GK-070, GK-071, GK-081, GK-082, GK-094)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | P-231..P-240 (run last, to document their results too) |
| Route | major |
| Spec | `docs/dialect.md`, `../gokotlinDocs/src/content/docs/` (`reference/agents.mdx`, concurrency, testing, CLI pages) |

## Goal
The documentation covers the genki wave-2 surprises that need no compiler change.

## Scope
- in: GK-070: `go { }` bodies need their own try/catch, an exception leaving a goroutine ends the program (next to the Bubble Tea callback rule in agents reference). GK-071: list every `select` case (`onReceive`, `onReceiveOk`, `onSend`, `onDone`, `onAfter`, `onTick`, `default`) with the kotlinx name a reader may look for (`onTimeout` → `onAfter`). GK-081: `gokt doctor` never downloads; `gokt setup` does, else the first build. GK-066: testing guide: the test binary as a child process (`executable()` + `-test.run=^TestX$` + an env guard) in place of `TestMain`. GK-094: the JDK, jars and gokt-bind are cached below `$HOME/.gokt` (and Go's module cache below `$HOME/go`); a changed `HOME` downloads again. GK-068: `is List<*>` on `Any?` is not supported (S3-08) - document the workaround (test for the expected element classes). GK-054 / GK-082: no doc change, recorded as won't-fix in the index note.
- out: compiler changes.

## Acceptance criteria
- [x] every item above is on the docs site (and `docs/dialect.md` where it is a dialect rule), examples run; `pnpm run publish` output committed in `documentation-static/` by the sentinel
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Won't fix (recorded here, no ticket): GK-054 rest (skip the copy of a local never used again: an escape analysis for one copy), GK-082 (smart cast vs `Condition is always 'false'` both come from Kotlin's own FIR analysis, unchanged by gokotlin; upstream), GK-094 (by design, documented).

## Completion note
- Date: 2026-12-11
- Summary: docs only, no compiler change. Facts checked in the code first: `gokt setup` exists (`launcher/src/main/kotlin/Launcher.kt` `setup`: JDK, jars, `gokt-bind`), `gokt doctor` never downloads (`Doctor.kt`: `--` lines; `--fix` only refreshes a JDK gokt downloaded earlier), caches `~/.gokt/jdk/temurin-25`, `jars/<version>`, `bind/<version>/bin`, `config` (`Settings.kt`, `GOKT_HOME`), `~/.gokt/workers` (Gradle plugin), Go's module cache; the seven `select` cases (`stdlib/src/gokotlin/Chan.kt` `SelectScope`, `stdlib/ext/concurrent/Concurrent.kt`).
  - GK-070: `guide/concurrency.mdx` (rules: a `go { }` body catches its own exceptions, example), `interop/channels.mdx` (rules), `reference/agents.mdx` (bullet next to the Go-errors bullet, with Go callbacks; "What fails" row), `docs/dialect.md` (bare `go { }` paragraph).
  - GK-071: `guide/concurrency.mdx` new section "Every `select` case" (table with imports, `onTimeout` -> `onAfter` and its hint), `interop/channels.mdx` (rules and "Differs" no longer say the `gokotlin.concurrent` cases are unsupported), `reference/not-supported.md`, `reference/agents.mdx`, `docs/dialect.md` ("Every case" bullet).
  - GK-081: `start/commands.md` (doctor row, new section "`gokt doctor` and `gokt setup`"), `start/install.md`, `reference/agents.mdx`, `docs/dialect.md` (installing paragraph).
  - GK-066: `guide/testing.mdx` new section "The test binary as a child process" (`executable()`, `-test.run=^TestWorkerChild$`, `WORKER_CHILD=1` env guard, `exit(3)`, exit code and stdout checked), `reference/agents.mdx`, `docs/dialect.md` (Testing).
  - GK-094: `start/install.md` new section "Where the caches live" (table, changed `HOME`, `GOKT_HOME` / `GOMODCACHE`, read-only module cache), `start/commands.md` (`GOKT_HOME` row), `reference/agents.mdx`, `docs/dialect.md`.
  - GK-068: `reference/not-supported.md` (row with the real diagnostic and the workaround), `decisions/casts.md`, `reference/agents.mdx`, `docs/dialect.md` (Casts).
  - GK-054 rest, GK-082: no doc change (won't fix, see Notes).
  - Also the docs-site pass for P-228..P-240 (brief part B): `guide/generics.mdx` (P-228), `start/libraries.mdx` (P-238), `interop/calling-go.mdx` (P-235 `any` view, `ptr(bytes)`, way back, limits; P-236 `[]byte` params; P-240 `toString()`; stale `os.stdout` example replaced by `http.defaultClient`), `interop/struct-tags.mdx` (ByteArray field JSON, Q588), `interop/bindings.mdx` (P-236 built-in list, fields, elements, new section "`[]byte` parameters take `null`"; P-240 Go-name hint), `interop/http-dsl.mdx` (P-237 `r.json` / `r.query` / `r.url`, example without stale `!!`), `decisions/go-interop.md`, `decisions/nullability.md`, `guide/null-safety.mdx`, `guide/exceptions.mdx` (P-234), `guide/functions-and-lambdas.mdx` (P-233), `guide/collections.mdx` / `guide/strings.mdx` (P-231), `start/commands.md` / `guide/testing.mdx` (P-239 packages after `--`), `start/multi-program.mdx` / `start/project-layout.mdx` (P-239 go.work warning), `guide/concurrency.mdx` / `interop/channels.mdx` (P-232 case arguments), `decisions/names-and-visibility.md`, `guide/objects.mdx`, `reference/not-supported.md` (P-240), `reference/agents.mdx` (all of them).
- Deviations from ticket/spec (+ ADR link): none.
- Findings / open questions added to docs/open-questions.md: Q598 (a Go value with `String()` in a string template is still reported although `toString()` works since P-240).
- Verification: every new example compiled and run in a scratch project (`gokt-jvm init`, `rt` replaced by the checkout's, `:cli:installDist` of HEAD), output as documented, `go vet` and `gofmt -l` clean on `gen/`, the diagnostics quoted copied from real runs; scratch removed. `(cd ../gokotlinDocs && NODE_USE_SYSTEM_CA=1 pnpm run publish)` -> 66 pages built, `documentation-static/` rewritten, the new anchors present.
