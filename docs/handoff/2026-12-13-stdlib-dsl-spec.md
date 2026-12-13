# Handoff 2026-12-13: stdlib workflow DSL spec (`docs/spec/08-stdlib-dsls.md`)

Design-only task (brief: one spec file, no code/tickets/docs edits, no Gradle; probes with installed `gokt` v0.7.0-alpha in `/tmp/dsl-probe-*`, deleted). Section 0 of the spec is done (principles, prerequisites X1..X9, probe list P1..P9, shared owner questions). Sections 1-7 were `> TODO (handoff)` at the first handoff; all done now (table below).

## Status per DSL

| DSL | Status | What remains |
|---|---|---|
| sql | done (section 1) | owner review |
| json | done (section 2) | owner review |
| os + io/fs | done (section 3) | owner review |
| slog | done (section 4) | owner review |
| os/exec | done (section 5) | owner review |
| testing + httptest | done (section 6) | owner review |
| summary table | done (section 7) | owner review |

Finished 2026-12-13 by a second agent: sections 1-7 written, section 0 updated (X1 = P-271, X2 = P-270, X9 no prerequisite since GK-068 is won't fix), probes P10 (slog `level = LevelDebug`, Kotlin `LogValuer`, `FileMode` fold through an inline default) and P11 (`decodeJson` overloads for class / `Map` / `List`) added to section 0.8. All Mermaid blocks parse (mermaid of `../gokotlinDocs`). The design notes below are the input and stay as history; where they differ, the spec wins (e.g. no `perm("644")` helper because of ADR-0049, `forEachOutputLine` in exec, `bodyText` in testing, `tempDirUntilReturn` only in fs, `rt.Subtest` for subtests).

## Probe results

All in spec section 0.8 (P1..P9). Do not repeat them. Short: inline vararg (X1) broken; slog `Attr` into `...any` wrong at runtime + vet (X2, silent miscompile, now ticket P-270; X1 is ticket P-271); `WalkDirFunc` lambda impossible (X3); nonNull gaps `slog.New`, `slog.NewJSONHandler`, `DB.BeginTx`, `DB.QueryRow(Context)`, `testing.T.Context` (X4); `@Test fun x(t: T)` rejected (X7); `as? Map<String, Any?>` rejected (X9); `defer` in inline fn lands in caller (P5); `ptr(nullableVar)` → `&x` (`**int64`) for Scan; httptest + kotlin.test passes.

## Facts with sources

- ext mechanism: ADR-0038 (+ amendments P-162, P-220, P-237), ADR-0039; ext files `stdlib/ext/http/Http.kt`, `stdlib/ext/concurrent/Concurrent.kt` (`@file:Suppress("NOTHING_TO_INLINE")`, `external class Group` pattern for rt types).
- built-in nonNull list: `launcher/src/main/kotlin/StubGen.kt:83` (`NON_NULL_DEFAULTS`; httptest NewRequest/NewRecorder/NewServer already in).
- inline vararg diagnostic: `compiler/backend/src/main/kotlin/gokotlin/backend/IrToGo.kt:2259`.
- `rt.TestRecover` must be directly deferred: `rt/testing.go:22`; generated test wrappers: golden `test_hooks` (`hooks_test.go`); ADR-0031 rejected a *hidden* `*testing.T` param, not an explicit one.
- `use` on Go closers and its heavy Go: golden `use_go_closer`; P-248 open (`tickets/tbd/P-248-use-as-function-defer.md`); Q439 (withLock shell).
- P-246 closure-free try shapes: dialect.md "try without the closure".
- Q588: ByteArray field in a JSON class marshals as numbers (not base64). GK-095: `List<T>?` is a JSON tri-state. P-152: decode targets need `var` + defaults. `r.json(Order())` pattern (no `T()` from reified), ADR-0038 amendment P-237.
- database/sql scans `**T`: `$GOROOT/src/database/sql/convert.go:490`.
- `os.CopyFS`: no overwrite (`fs.ErrExist`), follows symlinks in dir (go doc). `slog.GroupAttrs(key, attrs ...Attr)` exists (typed, avoids X2). Go 1.26+ range has `os.Root`, `t.Context()`, `t.Chdir()`, `b.Loop()`.
- json v2 is behind `goexperiment.jsonv2` in source but this Go 1.27.5 builds encoding/json from `v2_*.go` → `RawMessage = jsontext.Value` in stubs (P9). Treat json/v2 as non-goal; don't expose RawMessage.
- Name collisions: Kotlin param named like a Go package is renamed (`json` → `json_`, `rt` → `rt_`, Q161).
- No `slog`, `io/fs`, `testing` usage in genki; WalkDir absent because of X3.

## Genki "before" examples (`/home/caspian/development/gokotlin/genki/src/...`)

- sql: `main/kotlin/genki/sentinel/store/Runs.kt` (`create` tx 74-96, `query` row mapping 181-216, NullInt64/NullString), `Store.kt` (`migrate` tx 66-97, `queryString`, `tableNames`).
- json: `main/kotlin/genki/protocol/Codec.kt` (`when` + unmarshal), `sentinel/runs/Triggers.kt:81-90` + `Events.kt:91-98` (`var m = mapOf(); unmarshal(.., ptr(m))`), `test/.../api/RunsApiTest.kt:496-504` (`mutableListOf` + ptr); findings GK-010, GK-016, GK-067, GK-095.
- fs: `main/kotlin/genki/sentinel/agents/TreeHash.kt:24-86` (hand-rolled recursive walk, copyTree), `AgentRegistry.kt:101-126` (createTemp + chmod + rename atomic store), `sentinel/runs/LogSink.kt:135` (append via openFile flags), `FileMode("700".toInt(8))` everywhere.
- exec: `main/kotlin/genki/dsl/Engine.kt:231-256` (hostShell: env append, waitDelay, exit code via processState), `sentinel/runs/Git.kt:46-63` (git with Buffer stdout+stderr), `dsl/LocalSources.kt:31-43` (combinedOutput), `host/AgentProcess.kt:134-157` (start, setpgid, wait in goroutine); GK-066 (test binary as child), GK-067.
- testing: `test/kotlin/genki/sentinel/api/ApiTestSupport.kt:44-74` (`withApi`: mkdirTemp/try/finally removeAll, httptest newServer + close, `call()` helper with newRequest/Client.do/readAll), GK-017 (non-generic block helper). Go table-test model: `tests/e2e/http_dsl/game_test.go` in this repo.

## Design decided so far (section 0 of the spec)

Package rule `gokotlin.<last path element>`; no exception classes, `GoError` inline props; block-scoped by default, caller-scoped only under explicit names; explicit ctx-first overloads; reified only for zero values (X5); expected Go = target, noise table 0.6.

## Draft designs for sections 1-6

- **sql** (`gokotlin.sql`, header `database/sql context`): `DB/Tx/Conn.queryAll(sql, vararg args, map: Rows.() -> T): List<T>` (+ctx), `queryFirst` → `T?`, `forEachRow`, `queryValue<reified T>` / `queryValueOrNull` (X5, ErrNoRows → null), `transaction(block: Tx.() -> T)` (+ `ctx, opts`), `Rows.closeAtReturn()`, `GoError.isNoRows`. Row mapping = explicit `scan(ptr(local or r.prop))`; nullable column = `var x: Long? = null; ptr(x)` (no NullInt64). DSL bodies: no `return` inside `try` (P4). Duplicate per receiver (DB, Tx, Conn have no common Go interface). Non-goals: reflection/struct scan (D19), named params, migrations. Transaction state diagram: Begun → Active → Committed | RolledBack (exception, non-local return, ctx cancel). Note: block form with try/finally leaks the tx on a non-local `return`/`break` unless written with `finally { if (!done) rollback }` (P4 variant C does). Size M (+X1, X4, X5).
- **json** (`gokotlin.json`, header `encoding/json io`): `toJson(v): String`, `toJsonIndented`, `String/ByteArray.decodeJson(target): T` (fresh object, like `r.json`), `decodeJson<reified T>(text)` for collections/scalars (X5; class T → diagnostic), `Reader.forEachJson(make: () -> T) { }` (P8 loop), `Reader.jsonDecoder { disallowUnknownFields() }`, `Writer.jsonEncoder { setIndent(..) }`, `isValidJson`, `GoError.jsonSyntaxOffset`. Tree access phase 2 via `external` rt helpers (`rt.JSONObject(v) map[string]any`, `JSONArray`) because of X9/GK-068. Expected Go example `ParseSeen` with P-246 error check and `json_` rename. Size S (typed/stream) + M (tree).
- **fs** (`gokotlin.fs`, header `os io/fs path/filepath io`): `readText`, `writeText(path, text, perm)`, `appendText`, `forEachLine`, `writeAtomic` (createTemp+write+sync+close+chmod+rename), `withTempDir { }` / `tempDirUntilReturn()`, `walk(fsys, root) { path, entry -> GoError? }` (null / `skipDir` / `skipAll`; err param thrown; needs X3; crossinline block → one func literal), `copyFile`, `copyTree` = `os.CopyFS`, `exists`, `perm("644")` (ADR-0049 folding through inline param **unprobed**). embed.FS works as fs.FS. Note: WalkDir order ≠ byte-sorted rel paths (`a/b` vs `a.txt`), keep genki's sort. Open: `move` fallback copy+remove on EXDEV? `**` glob non-goal. Size M (+X3).
- **slog** (`gokotlin.slog`, header `log/slog io context`): `jsonLogger(w) { level = LevelDebug }` / `textLogger` (receiver HandlerOptions; `level = LevelDebug` assignability Level→Leveler **unprobed**), `attr(k, v)` overloads → `slog.String/Int/Int64/Bool/Float64/Duration/Any`, `groupAttrs` → `slog.GroupAttrs`, `Logger.debugIf(ctx) { msg }` → `if l.Enabled(..) { l.Debug(..) }`. Members `info(msg, vararg Any?)` win over extensions, so the X2 fix is required for `info("m", attr(..))`; `logAttrs` works today. Non-goals: ctx-carried logger, custom handlers. `LogValuer` implemented by a Kotlin class **unprobed**. Value med-low. Size S (+X2, X4).
- **exec** (`gokotlin.exec`, header `os/exec os io strings bufio syscall context`): `command(name, vararg args) { }` / `command(ctx, …) { }` (receiver Cmd), `inheritEnv(vararg kv)` → `append(os.Environ(), kv...)`, `stdinText(s)`, `outputText()`, `combinedText()`, `exitCode()` (ExitError → code, else throw), `GoError.exitCode: Int?`, `GoError.stderrText` (ExitError.Stderr set by Output, P6), `forEachLine { }` (StdoutPipe + bufio.Scanner + Start/Wait), `terminateGracefully(grace)` (`Cancel` = SIGTERM, `WaitDelay`), `pipeline(vararg cmds)`. Process state diagram: Built → Started → Exited(code) | Signaled | StartFailed; Run = Start+Wait. Open: pipefail semantics, trimming output. After-example: genki hostShell → `.exitCode()`, LocalSources.action → `combinedText()`. Size S-M (+X1).
- **testing** (`gokotlin.testing`, header `testing net/http/httptest net/http io strings`): phase 1 (no compiler change): `tempDirUntilReturn()`, `testServer(handler)` (caller-scoped `defer srv.Close()`), `Handler.serve(method, target, body?) { }`: ResponseRecorder, `rec.bodyText()`, `Response.text()`, `srv.get/post`. Phase 2 (X7): `@Test fun x(t: T)`, `t.subtest(name) { t -> }` = `t.Run(name, func(t) { defer rt.TestRecover(t); … })`, table-driven `for`, `t.cleanup`, `t.tempDir`, `t.context` (X4); benchmarks later. Overlap with an http client DSL: owner question. Size M.

## Draft summary / order

Value: sql high, exec high, json high, testing high, fs med (walk blocked), slog med-low. Order: X2 (silent bug) → X1 → X4 → sql + exec + json phase 1 → testing phase 1 → X7 + testing phase 2 → X3 + fs → X5 (+ `decodeJson<T>`, `queryValue<T>`) → slog → X9 json tree. X6 (P-248) improves all, not blocking.

## Open owner questions collected

Q-S1..Q-S3 in the spec. Plus: transaction block-scoped vs caller `defer`; rollback error ignored vs suppressed; json tree via rt helpers vs not at all; exec pipefail; fs `move` across devices; testing `@Test fun x(t: T)` vs receiver `T.x()`; whether `gokotlin.testing` also hosts http client helpers.

## Unverified / suspected

- `**int64` Scan at runtime (compiled only; no driver in probe).
- `FileMode` octal folding through an inline parameter.
- `level = LevelDebug` (Level → Leveler) type-check; Kotlin class implementing `slog.LogValuer` returning `Value` by value.
- X2 likely affects every `...any` variadic (fmt? `slog.Group(key, args ...any)`), not only slog; P-119 says the `any` parameter case is handled, the variadic case is not.

## Merge (second opinion), 2026-12-13

The owner pasted a second opinion ("B") under `## Second Opinion:` at the end of the spec. A third agent merged it (design only: no code, tickets, docs site or Gradle).

- **Where B is kept:** verbatim in `docs/research/2026-12-13-stdlib-dsl-second-opinion.md` (title, one line of context, then B unchanged, checked with `diff`). It is gone from the spec.
- **Where the merge is:** `docs/spec/08-stdlib-dsls.md` is now one design. Top: "What changed vs. A". Each package section has a table `| Idea | From | Verdict | Why |`; 0.10 judges B's cross-cutting rules; 7.3 lists the decisions taken in the merge; the end lists the open owner questions. Where this handoff's draft notes above differ from the spec, the spec wins.
- **Main changes vs. A:**
  - `transaction { }` stays block-scoped but uses B's Go, `defer tx.Rollback()` after `Begin` (no `done` flag). Since P-248 a transaction at the end of a function is exactly that `defer`.
  - The caller-scoped names are gone (`closeAtReturn`, `tempDirUntilReturn`, `testServerUntilReturn`).
  - One cleanup-error rule: release-only cleanup drops its error (Go's `defer x.Close()`), a close that completes a write is checked. A's `queryAll` used `use { }`, whose Go is the heavy suppressed-exception shape of golden `use_tail`.
  - New names: `queryFirst` / `queryFirstOrNull` (from B's `queryOne`), `value.toJson()` as an extension, `Cmd.runExitCode()` (was `exitCode()`).
  - Added from B: `inheritIO()`, `mkdirAll(path)`, `walkFiles`, `FS.readText`, `serveJson`.
  - httptest is its own package `gokotlin.httptest` and ships first. B's `t.Cleanup` server becomes `t.testServer(h)` in phase 2.
  - JSON tree helpers are not planned. The X4 entries are one ticket.
- **Rejected from B:**
  - an assertion library and top-level `test("..") { }` (ADR-0031, no top-level statements, `go test` discovery)
  - `row.long("id")` (a per-row `Columns()` + `[]any` wrapper)
  - slog `"k" to v` pairs (the member `info(msg, vararg Any?)` wins, the `Pair` reaches Go as `!BADKEY`; Go's `log.info("m", "k", v)` works today)
  - `fromJson<User>()` for classes (zero value is a nil pointer, defaults skipped)
  - builders that need a class (`directory { }`, walk builder, `logger { json { } }`, `environment { }`, `app.request { }`, `expect(response) { }`)
  - new enums (`LogLevel`, `Isolation`, `SystemOutput`)
  - `moveFile`, `delete`, `timeout =`, implicit `ctx`
  - topic package names
- **Facts checked during the merge:**
  - P-248 is done: tail `try` / `use` is a function `defer`. Its rest is P-272 (open).
  - P-270 is done. P-271 is open (in progress).
  - Per-property `@GoTag("json", name, options)` and `@GoTag.Json(..)` already exist (`stdlib/src/gokotlin/GoTag.kt`), and so does `@GoEmbed` with `go.embed.FS` (ADR-0041).
  - `GoError` has a private constructor.
  - kotlin.test has `assertFailsWith<T>`.
  - e2e `gin_sqlite` already uses `modernc.org/sqlite`.
  - `slog.Logger` has the members `with(vararg)` / `withGroup`.
  - All 16 Mermaid blocks parse with mermaid 12.4.1 of `../gokotlinDocs`. That needed a DOMPurify stub; the scripts are in `/tmp/mmd-check`, nothing in the docs tree changed. Every expected-Go block passes `gofmt -l`.
- **New unprobed claims** (spec 0.9, U1..U6), each assigned to a ticket:
  - U1: `throw errNoRows!!` keeps `errors.Is`.
  - U2: `embed.FS` passes as `fs.FS`.
  - U4: a lambda for `Cmd.Cancel`.
  - U5: the DSL bodies get the P-248 tail shape. Probe P4 predates P-248.
- **Open owner questions (3):**
  - OQ1: the `*testing.T` in Kotlin tests. `@Test fun x(t: T)` needs an ADR-0031 amendment and compiler work (X7).
  - OQ2: an HTTP client part of `gokotlin.http` (B's `apiClient`).
  - OQ3: confirm the order. json and httptest come first (no compiler work), sql and exec follow as soon as P-271 lands.
  - The other 19 of A's 21 questions are answered in 7.3.
- **Next step:** owner review. After that the DSL tickets come from spec 7.1 (json, httptest phase 1, X4, sql, fs, exec, slog, then X7 / X3 / X5 work).
