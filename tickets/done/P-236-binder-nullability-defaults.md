# P-236 · Binder: built-in never-nil list for well-known stdlib symbols, `[]byte` parameters accept null (GK-058, GK-063, GK-075)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | — |
| Route | major |
| Spec | ADR-0048 (built-in `bind.nonNull` list), ADR-0009 rule 4, `stubgen/PackageStub`, `TypeMapper.nonNullResult` |

## Goal
Common Go stdlib calls need no `!!` and no `bind.nonNull` entry; Go's append-style `dst []byte` takes `null`.

## Scope
- in: extend ADR-0048's built-in list with symbols whose Go docs say they are never nil: `os.Stdin`/`Stdout`/`Stderr`, `encoding/base64.StdEncoding`/`URLEncoding`/`RawStdEncoding`/`RawURLEncoding` (and `encoding/base32` equivalents), `net/http.MaxBytesReader`, `crypto/hmac.New`, `net/http/httptest.NewRequest`/`NewRecorder`/`NewServer`, `bufio.NewScanner`/`NewReader`/`NewWriter`, `bytes.NewBuffer`/`NewReader`, `strings.NewReader`; the elements of `os.ReadDir` / `fs.ReadDir` results (`List<DirEntry>`, not `List<DirEntry?>`). GK-063: the server-side `http.Request.URL` field non-null if `bind.nonNull` can name fields (add field support `<path>.<Type>.<Field>` if missing). GK-075: a `[]byte` **parameter** is `ByteArray?` (nil is a valid Go slice; a non-null argument still fits).
- out: a general nil analysis of Go code.

## Acceptance criteria
- [ ] each new built-in entry cited with the Go doc sentence or constructor reason in ADR-0048's amendment; `docs/dialect.md` + docs site list updated
- [ ] `gcm.seal(null, nonce, plaintext, aad)`, `mac.sum(null)` compile and run; `rawURLEncoding.encodeToString(b)`, `stdin.name()`, `bufio.newScanner(stdin)` need no `!!` (golden or binder test)
- [ ] existing `!!` uses on these symbols still compile (an `Unnecessary non-null assertion` warning is fine)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
genki lists nine such symbols in two `gokt.yaml` files. Reproduced on master: `Only safe (?.) or non-null asserted (!!.) calls are allowed on a nullable receiver of type 'Encoding?'` / `'File?'`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `stubgen/NonNullSymbols.DEFAULTS` lists `os.Stdin` / `Stdout` / `Stderr`, `os.ReadDir`, `io/fs.ReadDir`, the base64 (`Std`, `URL`, `RawStd`, `RawURL`) and base32 (`Std`, `Hex`) encodings, `net/http.MaxBytesReader`, `net/http.Request.URL`, `crypto/hmac.New`, `httptest.NewRequest` / `NewRecorder` / `NewServer`, `bufio.NewScanner` / `NewReader` / `NewWriter`, `bytes.NewBuffer` / `NewReader`, `strings.NewReader`. `bind.nonNull` names struct fields (`<path>.<Type>.<Field>`): the property is non-null and every read is `rt.NonNil(r.URL, "http.Request.URL")` (`PackageStub.field`; the backend's read path already checked `nonNull` of a package variable, the same code serves a field). A listed function whose result is a slice of nilable elements returns non-null elements (`TypeMapper.nonNullElements`: `readDir(name): List<DirEntry>`), and `rt.NonNil` / `rt.NonNilResults` check each element of a slice (`rt/null.go` `hasNilElement`: "os.ReadDir returned a nil element where its binding declares non-null elements"). A `[]byte` parameter of a call that Kotlin makes is `ByteArray?` (`PackageStub.signature`, `isByteSlice`); the parameters of interface methods, of the struct methods that implement them, of callbacks, varargs and `[N]byte` stay `ByteArray`. Append-style detection (P-68) also reads the doc's first sentence over line breaks, so `cipher.AEAD.Seal` / `Open` take `dst = null`. The launcher's generated Go (`gokt/`) was regenerated (`launcherSync`): `os.Stdout` / `Stderr` / `Stdin` are read through `rt.NonNil` instead of `rt.IfaceOrNil`.
- Deviations from ticket/spec (+ ADR link): `gcm.seal(null, nonce, plaintext, aad)` works through the P-68 append-style rule (first sentence), not through the general `[]byte` rule: `Seal` is a method of the Go interface `cipher.AEAD`, whose parameters stay non-null so that Kotlin implementations of Go interfaces (`override fun write(p: ByteArray)`) keep compiling. So `additionalData` of `seal` still takes a `ByteArray`, not `null`. The slice-element rule applies to listed symbols only. [ADR-0048](../../docs/adr/0048-non-null-go-results.md) amendment P-236 (symbol table with the Go doc reasons, fields, elements), [ADR-0009](../../docs/adr/0009-go-binding-stubs.md) amendment P-236 (`[]byte` parameters).
- Findings / open questions added to docs/open-questions.md: Q596 (non-null elements only for listed symbols; `(*os.File).ReadDir` not listed).
- Verification: `./gradlew :compiler:driver:test --tests 'gokotlin.driver.stubgen.*' --tests gokotlin.driver.ProjectConfigTest` pass (3 new P-236 tests, P-166/P-160 expectations updated); `(cd rt && go vet ./... && go test ./...)` pass (`TestNonNil` element rows); `./gradlew goldenTest -Pcase=<c>` pass for the new `go_nonnull_stdlib` and for `go_field_writes`, `go_func_field_reads`, `go_transitive`, `http_dsl`, `http_dsl_smoke` (their `!!` removed, `.go` regenerated), `concurrent_group`, `concurrent_suspend_bridge`, `ctx_http`, `go_bytes_bytearray`, `go_bytes_string`, `go_iface_result`, `go_iface_writer`, `go_import_formatting`, `go_nil_slice`, `go_nonnull_results`, `go_result_tuple`, `http_dsl_server`, `import_alias_go`, `top_level_iface_var`, `use_go_closer`; `./gradlew e2eTest -Pcase=` `go_binder_gaps`, `io_writer`, `http_server`, `http_dsl` pass; `./gradlew launcherSync` (4 files of `gokt/` changed) then `./gradlew launcherCheck` OK. Full `goldenTest` / `check` left to the sentinel gate.
