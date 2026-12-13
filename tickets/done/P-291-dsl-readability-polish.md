# P-291 · Readable Go polish found by the DSL probes: `string(b)`, discarded results (spec 08 X8)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | — |
| Route | major |
| Spec | docs/spec/08-stdlib-dsls.md#07-cross-cutting-prerequisites |

## Goal
Generated Go reads like the hand-written targets of spec 08.

## Scope
- in: a Go call whose `error` is dropped on purpose (release-only cleanup, spec 08 §7.3 #3) as `defer x.Close()` / `_ = x.Close()` instead of a recover closure: today `try { .. } finally { try { body!!.close() } catch (_: Throwable) {} }` in `gokotlin.httptest`'s `Response.bodyText()` is ~12 lines of nested closures (Q682); the arguments of an inline `vararg` call forwarded to a Go variadic as the plain call (`db.Query(q, repoId)`, not `_t1 := []any{repoId}; db.Query(q, _t1...)`; no `[]any{}` for an empty call; Q687, Q721); the P-281 noise of Q694 (open flags as magic ints `1|64|1024` instead of `os.O_WRONLY|os.O_CREATE|...`, `perm := fs.FileMode(0o644)` blocks, recover closures in `exists` / `readTextOrNull`); the P-282 noise of Q696 (`inheritEnv` as `rt.Ptr(append(..))` + `*all = append(..)` instead of `append(os.Environ(), kv...)`) and Q697 (`code := 0; _ = code`, `rt.StructOf[exec.ExitError]` + `ProcessState.ExitCode()` instead of `errors.As` + `ee.ExitCode()`); the P-283 noise of Q701..Q703 (slog Attr arguments via pointer temporaries `_t1 := rt.Ptr(slog.String(..)); j.Info("m", *_t1)` instead of inline `slog.String(..)`; level constants in temporaries in `ifEnabled`) and Q699 (unused block value `result := ..; _ = result`); Q718 (a walk visitor with `return@walk skipDir` among several statements is `for { .. break }` with an `_t` error and `rt.WrapError(fs.SkipDir)`; every visitor reading a Go stub gets `defer rt.Caught(&result)`, Q714); Q725 (P-286 stream: `rt.NotNil(c.Process)`, `rt.NonNil(rt.Must(c.StdoutPipe()))`, the `Cancel` literal's `defer rt.Caught`); a string constant that contains `"` or a newline and no backquote is a Go raw string (`` `{"id": 1}` `` instead of `"{\"id\": 1}"`), also as a part of a concatenation (JSON / JSON Schema written with `$$"""..."""`, verified 2026-12-13); `string(b)` for a Go `[]byte` known to be UTF-8 output instead of the current conversion; a discarded `fResult` as `_ = f()`, and in a `finally` as `defer f()`; Q666 (inline-folded constant in a temporary) if cheap
- out: —

## Acceptance criteria
- [x] golden `httptest_dsl` `bodyText` becomes `defer resp.Body.Close()` (or `_ = ...Close()`), `json_dsl` `toJson` becomes `string(...)` (Q678)
- [x] goldens show the forms, no `.out` changes
- [x] Definition of Done 3
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Probes P1, P5. Any time; readability only.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.

## Completion note
- Date: 2026-12-13
- Summary:
  - Dropped errors (Q682, X8): `IrToGo.discarded` writes an unread `fResult` wrapper (`rt.ResultErr` / `rt.ResultOf*`) as `_ = f()` / `_, _ = f()`; `errorCheckTry` writes `try { c.close() } catch (_: Throwable) {}` as `_ = c.Close()` instead of an empty `if`. `TryShapes.deferredCall` + `IrToGo.deferFinally` defer such a call as it is in a `finally`: `defer rows.Close()`, `defer tx.Rollback()`, `defer os.RemoveAll(dir)` (package function with constant / stable `val` arguments), `defer body.Close()` for a Go interface method on a local `val` that holds `x!!` (a parameter keeps the func literal, Go may pass nil). `gokotlin.httptest` `Response.bodyText()` hoists `val body = body!!`, so it is `body := rt.NotNil(resp.Body); defer body.Close()`. A panic inside the Go method itself (not its error) now goes on, as in Go and as P-246 error checks already treat Go calls; before, the recover closure swallowed it.
  - `string(b)` (Q678, Q730): `IrToGo.goBytesText` folds `rt.DecodeToString(rt.Int8s(x))` to `string(x)` (the same conversion of the same bytes: DecodeToString is `string(Bytes(b))`, Bytes undoes Int8s; malformed UTF-8 is kept byte for byte in both, Q745). A dropped `string(x)` keeps only `x`.
  - Vararg forwarded to a Go variadic (Q687, Q721): `ReturnableBlocks.collapse` splices a vararg argument read once as a spread into another call's vararg when every element is a constant, a Go constant or a read of a `val` / parameter (`db.Query(q, repoId)`, `exec.Command("pwd")`); an element with an effect or a `var` keeps the slice.
  - Go constants as inline arguments (Q666, Q702, Q701): `goConstant` / `goValue` in `ReturnableBlocks` (stub `external val` reads, `FileMode(const)` / `"644".toInt(8)` via the shared `radixLiteral` in `LowerUtil.kt`, operators / conversions of named Go integers over such values, no `/ % << >>`) need no temporary, so `3.seconds` no longer spills the `attr(..)` arguments before it.
  - Raw strings: `BasicLit.string` writes a raw string for a constant with a `"` or three non-empty lines, printable ASCII and `\n` only, no backquote; the printer writes literal lines unindented and counts them for `//line`.
  - Q714: `TryShapes.safe` accepts the read of a Go package variable / constant (no `nonNull`, safe conversion), so `{ _, _ -> errUseLastResponse }` has no `defer rt.Caught` (`gokt/Http.go`). A Go call whose value is dropped is an error-check site even when its result is `nonNull` (`exists`: `if _, err := os.Stat(p); err != nil`).
- Skipped (Q rows stay open): Q691 / Q703 (`rt.NonNil` wrappers, the ADR-0048 check by design); Q694 open flags `1|64|1024` (fir2ir folds stub `const val`s, Q746) and `readTextOrNull` (Go call inside `decodeToString`, no error-check site); Q696 `inheritEnv` (the `MutableList` box of `Cmd.Env`, needs a collection form); Q697 `code := 0; _ = code`, Q699 `result := ..; _ = result` (unread local of an inlined body, Q747), `ProcessState.ExitCode()` (stub `via`), `errors.As`; Q718 `for { .. break }` of an early `return@walk` (ReturnableBlocks shape) and `defer rt.Caught` around `entry.isDir()` (a method call may throw); Q725 `rt.NotNil(c.Process)` and the `Cancel` literal's `defer rt.Caught` (the ext's `!!`).
- Deviations: a newline-only string becomes raw only with three non-empty lines (`"done\n"`, `"a\nb\n"` stay escaped: more readable); no ADR (readability, no semantics change except the documented Close-panic case).
- Findings: Q745 (malformed UTF-8 vs JVM U+FFFD), Q746 (stub const names), Q747 (unread callee locals). Resolved rows moved to close_questions: Q666, Q678, Q682, Q687, Q701, Q721, Q730; partly resolved notes on Q694, Q697, Q699, Q702, Q714, Q725.
- Docs: `docs/dialect.md` (string templates: raw strings; inline arguments: Go constants; vararg; Bytes; "A dropped error"; httptest `bodyText`; exec vararg), spec 08 0.6 / 0.7 X8 and §x.3 comments. Docs site (`../gokotlinDocs`) not touched (out of this tree copy, per brief): pages for interop errors / strings need the same update.
- Verification: full `goldenTest` 522 passed after `-PupdateGolden` (39 `.go` changed, every diff reviewed, no `.out` changed; new golden `readable_go_polish` with negatives: var receiver, interface parameter, computed package-function argument, effectful / var vararg elements, quoted strings); `e2eTest -Pcase=` httptest_dsl, json_dsl, sql_dsl, http_client, kotlin_tests PASS (run before the last backend changes: goValue / singleExpression, package-function defer, dropped-value error check; to rerun); `:compiler:goast:test :compiler:backend:test` PASS (new QuoteTest / PrinterTest cases); `launcherSync` (23 files of `gokt/` changed, reviewed) then `launcherCheck` OK.
