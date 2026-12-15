# P-329 · A Kotlin implementation of a Go interface method returns Go sentinel errors (`io.EOF`) as themselves (MK-18)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | P-314 |
| Route | major (interop codegen) |
| Spec | docs/dialect.md#calling-go-s5-07, ADR-0038 (P-287 / P-314 amendments) |

## Goal
`override fun read(p: ByteArray): Int` of a Kotlin `io.Reader` can end the stream: a thrown `GoError(io.EOF)` reaches Go as `io.EOF` itself, so `io.Copy` / `io.ReadAll` stop cleanly.

## Scope
- in: `rt.Try` (method adapters for Go interfaces with an `error` result) unwraps a thrown `GoError` to its Go error, as `rt.CaughtValue` does for lambdas since P-314; `errors.Is(err, io.EOF)` holds in Go.
- out: a nicer Kotlin spelling for "end of stream" (note an idea, do not build it).

## Acceptance criteria
- [x] golden or interop test: a Kotlin `io.Reader` over a string, `io.ReadAll(r)` returns the text and no error; the same through `bufio.Scanner`.
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: text handed to the sentinel; full gate by the sentinel).

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-329, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

## Completion note (2026-12-15)
- Summary: the Go method of a Kotlin member that implements a Go interface method with an `error` result (`GoInterfaces.wrapper`) now runs the member under `rt.TryImpl` / `TryImplErr` / `TryImpl2` / `TryImpl3` (new, `rt/gocall.go`) instead of `rt.Try*`. They are `Try*` with one difference: a thrown `GoError` is the Go error that it wraps (`unwrapGoError`, shared with `rt.CaughtValue` of P-314). `throw eof!!` in `override fun read(p: ByteArray): Int` returns `io.EOF` itself, so `io.ReadAll`, `io.Copy` and `bufio.Scanner` stop cleanly; a `GoError` around a `%w` error returns that error (`errors.Is` sees through as before); any other exception, a Go runtime error and a foreign panic behave as before. Covered paths: every member that implements a Go method with an `error` result (0, 1, 2, 3 values; final, open via `self`, objects, Kotlin interfaces extending Go interfaces, across packages: all go through the one wrapper); `(T, error)` lambdas unchanged (already unwrap, P-314).
- Deviations: (1) `rt.Try` itself is not changed, new helpers instead: `rt.Try` / `TryErr` are also the `@Throws` wrapper (ADR-0030 #5: a Kotlin caller of another package throws the same GoError object again, with its stack) and the helper a Go consumer wraps a panicking Kotlin function with; their meaning stays. (2) `rt.Caught` (P-287 lambdas with a single `error` result) is not changed: its documented rule keeps a thrown GoError as the wrapper (`return skipDir`); Q796 asks whether it should follow. ADR-0038 amendment P-329.
- Nicer Kotlin spelling for "end of stream" (idea only, not built): a stdlib `inline fun endOfStream(): Nothing = throw eof!!` in `gokotlin.io`, or a `-1` / `0`-at-end convention of `read` that the wrapper turns into `(0, io.EOF)`; the first is a one-liner without new semantics, the second would differ from Go's contract (`0, nil` is a legal Go result).
- Findings: Q796 (the P-287 `rt.Caught` rule differs), Q797 (a `GoError` given to a Go `any` parameter is the rt wrapper: `fmt.Errorf("%w", err)` text `GoError: ...`), Q798 (silently wrong: a Kotlin call of a Go `Read` drops the `n > 0` bytes returned with an error; `gzip.Reader` returns `(11, EOF)` from its first `Read`).
- goktmark (not edited here, outside the tree copy): remove the MK-18 workaround in `src/test/kotlin/goktmark/renderer/html/HtmlTest.kt:79` (`readerOnly` = `io.LimitReader(strings.NewReader(s))` back to `private class ReaderOnly(private val r: go.io.Reader) : go.io.Reader { override fun read(p: ByteArray): Int = r.read(p) }`, the shape the golden covers), set the README MK-18 row to `fixed in <version>/P-329, workaround removed`, re-run `scripts/parity.sh` (0 diffs) once goktmark builds against a gokotlin with this change.
- Verification: `goldenTest -Pcase=go_reader_impl_eof` PASS (new; fails at run time with "GoError: EOF" when `TryImpl` uses the old `caught`); `-PupdateGolden` on the interface goldens `go_iface_error`, `go_iface_writer`, `go_iface_open`, `go_iface_object`, `go_iface_kotlin_extends`, `go_iface_nil_result`, `go_iface_packages`, `go_multi_override`, `go_runtime_error_recover`, `go_func_type_value_error` PASS (only `rt.Try*(` -> `rt.TryImpl*(` in the .go, .out unchanged); unchanged and PASS: `kdoc_comments`, `export_errors`, `export_defaults`, `export_throws_generic` (`@Throws` keeps `rt.Try`), `go_func_type_error_result`, `go_func_pass_through`, `go_errors`, `go_error_identity`, `go_iface_result`, `try_error_checks`; `e2eTest -Pcase=io_writer`, `go_iface_nil_claims`, `go_func_keyfunc` PASS; `:compiler:backend:test` PASS; `(cd rt && go vet ./... && go test ./...)` ok (new `TestTryImplUnwrapsTheThrownGoError`, `TestTryImplEndsAGoReadLoop`, both fail with the old behaviour). Full gate: by the sentinel.
