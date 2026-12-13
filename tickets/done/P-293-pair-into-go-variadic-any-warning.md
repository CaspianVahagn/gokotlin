# P-293 · Warn when a Kotlin `Pair` goes into a Go `...any` (`log.info("m", "k" to v)` prints `!BADKEY`)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | P-283 |
| Route | major |
| Spec | docs/spec/08-stdlib-dsls.md#09-claims-not-probed-checked-by-the-ticket-named |

## Goal
Valid-looking Kotlin that slog prints as `!BADKEY` (and `go vet` flags) gets a compiler warning with `.kt:line:col`.

## Scope
- in: a warning (not an error) for a `kotlin.Pair` element of a Go variadic `...any` parameter; message names Go's key-value form
- out: —

## Acceptance criteria
- [x] golden with the warning text
- [x] `docs/dialect.md`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
P-283 (Q704) confirmed U6: `log.info("m", "k" to 1)` compiles to `.Info("m", &rt.Pair[string,int]{..})`, `go vet` fails with "should be a string or a slog.Attr" and slog prints `!BADKEY="(k, 1)"`. Since vet already fails, the warning must fire at the Kotlin site before Go is emitted.
Found by the spec 08 merge (U6). Confirm U6 first in P-283.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.

## Completion note (2026-12-13)
- Summary: `compiler/backend/.../KeyValuePairs.kt`, a check on the IR of the program's files before any lowering (beside `LibraryBoundary` / `TestBoundary`, called by `Driver.compileOnce`): a Kotlin `Pair` (also `Pair?`) at a key position of a key-value function of `log/slog` is a **warning** (`GoktDiagnostic(warning = true)`, `.kt:line:col` of the `Pair`); the build goes on and the Go is unchanged. Message: `a Kotlin Pair is one value in the ...any of slog.Logger.Info, not a key and a value: slog logs it as !BADKEY and go vet fails; pass the key and the value as two arguments ("k", v) or as attr("k", v) of gokotlin.slog` (without "go vet fails" where vet does not check: a spread, `slog.With`).
- Scope choice (brief option (b)): only slog's key-value functions, `go vet`'s list (package `Debug`/`Info`/`Warn`/`Error`, the `...Context` forms, `Log`, `Group`; `Logger` the same plus `With`; `Record.Add`) plus the package `slog.With`. Any other Go `...any` is no key-value list: `fmt.Println("k" to 1)` prints `(k, 1)` as Kotlin does, so it is no finding.
- Key positions follow slog's `argsToAttr`: a `String` takes the next argument as its value (`log.info("m", "p", "k" to 1)` is no finding), an `Attr` is whole, another value is one `!BADKEY`; after `Any` / an interface / `String?` / a type parameter the position is unknown and a `Pair` is not reported (no false positives). `*arrayOf(..)` is read element by element; a spread of another `Array<Pair>` at a key position is reported (`fun kv(vararg ps: Pair<String, Any?>) = log.info("m", *ps)`). One warning per call; a call in an `inline` function is reported once, at the function.
- Golden runner: `<case>.warn` (the warnings of a case that compiles, compared like `.err`) and `<case>.vet` (go vet must fail with each line as a substring), documented in spec 07; runner fixtures `pass_warn`, `fail_warn`, `pass_vet`, `fail_vet_clean`.
- Tests: golden `slog_pair_warning` (9 warnings incl. `Logger.With`, `Logger.Log` after an `Attr`, after a key-value pair, a literal spread, `slog.Group`, package `slog.Info` / `slog.With`, the spread of `Pair`s in a function; negatives: key-value form, `attr`, a `Pair` as a value, after an `Any`, `fmt.Println`, a user `vararg`, a `Pair` in a list; `.vet` has the 6 vet findings, `.out` the `!BADKEY` lines); `compiler/driver/.../KeyValuePairsTest.kt` (the position table, `Record.add`, `Pair?`, a lambda, a generic `T`, `String?`, `fmt.Sprintf`, an inline function reported once).
- Deviations: the warning is slog-only, not "any Go `...any`" (the ticket Scope): the brief's option (b), so `fmt` has no false positives. DoD 2: the golden's `go vet` fails on purpose (that is the finding); `.vet` pins the findings. No ADR: a warning, no dialect rule changed.
- Findings: Q735 (other key-value Go APIs such as zap / logr and promoted `Logger` methods are not checked). Q704 moved to `docs/close_questions.md`.
- Verification: `goldenTest -Pcase=slog_pair_warning`, `slog_dsl`, `go_struct_value_to_any`, `nonnull_defaults_dsl`, `go_ptr_receiver_temp` (the four slog goldens also with a temporary empty `.warn`: no warning), 15 more goldens with a `Pair` and Go calls (`go_nonnull_stdlib`, `vararg_any_box`, `inline_vararg`, `http_dsl`, `sql_dsl`, `go_iter_seq`, `mapof_inline_entries`, `vararg_eval_order`, `bytearray_any_boundary`, `type_param_value_to_any`, `go_field_writes`, `try_error_checks`, `channels`, `go_err_discarded`, `go_multi_override_unsupported`) pass; `:compiler:backend:test`, `:compiler:driver:test`, `:tests:runner:test` pass.
