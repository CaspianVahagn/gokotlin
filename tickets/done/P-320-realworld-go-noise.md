# P-320 · Readable Go from gokt-realword: redundant `rt.NonNil`, KDoc blank line, `*&` reads, spread copies; inline `try` bodies (RW-15, RW-13)

| Field | Value |
|---|---|
| Stage / WP | post-POC (gokt-realword findings, from P-313) |
| Depends on | P-315 (non-null list entries) |
| Route | major (codegen) |
| Spec | CLAUDE.md Definition of Done 3, ADR-0048 (non-null list), Q765 |

## Goal
The Go generated for gokt-realword loses the noise a Go reviewer would strike.

## Problem (RW-15, RW-13)
- `rt.NonNil(context.Background(), "context.Background")`, `rt.NonNil(os.Stdout, "os.Stdout")` although both are on the built-in non-null list; `rt.NonNil(r.Context(), "http.Request.Context")` on every request.
- `*&os.Args` for a plain read.
- A KDoc comment becomes `// text` followed by an empty `//` line before the declaration (also gokt-1brc).
- A list spread into a `vararg Any?` is copied twice (`append([]any{}, args...)`, `rt.WidenList[any](append([]int64{}, ids...))`); related Q765.
- A `Time` property of a class is a `*time.Time` (one heap copy per row); Go keeps the struct by value. Investigate; if a value-type rule for Go structs exists or is cheap, apply; otherwise Q-row.
- RW-13: an `inline fun` with `try`/`catch` is copied into every call site (19 handlers × 20-line `recover` + type switch; 2292 vs 1791 lines with a plain `fun`). Docs note in the inline guide / readable-Go section; a compiler hint only if cheap.

## Scope
- in: each bullet fixed, or a Q-row / CHANGELOG won't-fix with the reason.
- out: P-310 pointer syntax.

## Deliverables
- codegen changes with goldens (update affected goldens with `-PupdateGolden`, review every changed `.go`)
- docs site note for RW-13

## Acceptance criteria
- [x] goldens showing no `rt.NonNil` around non-null-list values, no `*&` read, no blank `//` after KDoc, a single copy (or none) for a spread into `vararg Any?`
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: edits handed to the sentinel, see the note)

## Completion note
- Date: 2026-12-15
- Summary:
  - **`rt.NonNil` around built-in symbols (RW-15):** the stub generator (`launcher/src/main/kotlin/StubGen.kt`, `StubModel.kt`) marks a symbol of `NON_NULL_DEFAULTS` `trusted` when it is a function, a package variable or a method of a type that is no interface; its stub stays non-null but carries no `nonNull` positions, so the backend emits the plain call or read (`context.Background()`, `os.Stdout`, `r.Context()`, `io.Discard`, `ctx, cancel := context.WithCancel(bg)` without `rt.NonNilResults`, `rt.Must(db.BeginTx(..))`). Kept checked: the field `net/http.Request.URL` (a Kotlin-built `Request()` has a nil `URL`), the interface method `net.Listener.Addr` and its implementations (P-315: a Kotlin implementation may return null), every symbol of a project's `bind.nonNull` (a built-in symbol listed by the project stays trusted). Recorded in the ADR-0048 amendment P-320.
  - **`*&x` (RW-15):** `GoTidy` folds `Star(Unary("&", x))` to `x` (also inside one `Paren`), reads and assignment targets alike; `*&T{}` stays (a composite literal is no variable: `(*&T{}).M()` of a pointer method needs the address). `*&os.Args`, `*&cmd.Env`, `*&s.Hits = 10` (inlined `ptr`) are gone.
  - **KDoc blank `//` (RW-15):** gofmt adds `//` between doc text and a trailing directive. The printer now writes the declaration's `//line` above the comment, an empty line apart, with the line shifted so that the declaration lands on its Kotlin line (column 1); fallback to the old order when the shifted line is < 1 or the variable has `//go:embed`.
  - **Spread into `vararg Any?` (RW-15, Q765):** `IrToGo.spreadAs` (Go variadics only) drops the `toTypedArray` copy inside a widening copy: `rt.WidenList[any](append([]int64{}, ids...))` is `rt.WidenList[any](ids)` (same for `rt.PtrList`, `rt.WidenStructList`). A list already `[]any` keeps its single copy (`append([]any{}, args...)`, owner question Q765 left open). A nil list is passed as nil (what Go passes for no arguments) instead of an empty slice; Kotlin varargs are not touched.
  - **`Time` property as `*time.Time`:** investigated, no value-type rule for bound Go structs exists (ADR-0009 / D11 hold them by pointer; `Unmarshal*` / `rows.scan(t)` rely on it). Q790, belongs with P-310.
  - **RW-13:** docs note in `docs/dialect.md` (inline section, "Size: an inline body is copied to every call"); no compiler hint (Q791).
- Deviations from ticket/spec (+ ADR link): built-in symbols are trusted rather than the user's `bind.nonNull` list ([ADR-0048 amendment P-320](../../docs/adr/0048-non-null-go-results.md)). The column of a documented declaration's `//line` is 1 (Go uses columns only in compiler messages). Docs site not edited here (tree rule of the brief): the edits are in the major report for the sentinel.
- Findings / open questions added to docs/open-questions.md: Q790 (Go structs by value / `time.Time`), Q791 (no hint for inlined `try` bodies); Q765 updated (the widened double copy is gone).
- Verification: new golden `go_spread_vararg_any`; regenerated and reviewed (`-PupdateGolden`, all PASS): `kdoc_comments`, `iterable_everyday_calls` (KDoc), `go_field_writes`, `ptr_inline_param`, `inline_vararg_fresh_spread` (`*&`), `concurrent_context`, `concurrent_coroutine_interop`, `concurrent_group`, `concurrent_named_imports`, `concurrent_select`, `concurrent_suspend_bridge`, `ctx_http`, `exec_dsl`, `exec_stream`, `ext_star_imports_together`, `fs_dsl`, `go_func_type_error_result`, `go_iface_nil_result`, `go_nonnull_results`, `go_nonnull_stdlib`, `go_struct_value_to_any`, `http_client`, `http_dsl`, `http_dsl_server`, `http_dsl_smoke`, `http_handler_wrap`, `httptest_dsl`, `mapof_inline_entries`, `nonnull_defaults_dsl`, `slog_dsl`, `slog_pair_warning` (its `.vet` column 113 -> 80: the vet position moved with the removed `rt.NonNil(`), `sql_dsl` (trusted symbols). Unit tests: `:compiler:goast:test` (PrinterTest: doc with directive above, the fallbacks, `var a, b`), `:compiler:backend:test --tests '*GoTidyTest*'` (`*&`), `:compiler:driver:test --tests '*StubGeneratorTest*' '*DriverTest*' '*LineCoverageTest*' '*GoCallsTest*'` green. `./gradlew launcherSync` twice (the second with the new native stubs), a third run byte-identical; `go vet ./gokt/...` and `gofmt -l` clean.

