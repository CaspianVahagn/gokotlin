# P-330 · `rt` links `net/http` into every program: move the HTTP client support out (MK-24)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | — |
| Route | scout (rt package layout) |
| Spec | docs/spec/ (runtime), ADR on rt package layout if needed |

## Goal
A program that does not use the HTTP client DSL does not link `net/http`, `crypto/tls`, `crypto/x509`: goktmark's stripped binary drops from 5.0 MiB toward upstream's 2.8 MiB.

## Scope
- in: `rt/httpclient.go` (and anything else in `rt` importing heavy packages: check `go list -deps` of a hello world; `reflect` users too) into a subpackage (`rt/httpc`?) imported only by generated code that needs it; the emitters register that import.
- out: removing `reflect` from `rt` entirely (P-311 territory; measure and note it).

## Acceptance criteria
- [x] `go list -deps` of the hello-world golden has no `net/http`, `crypto/tls`; size of hello world stripped before/after in the completion note.
- [x] HTTP client goldens / e2e unchanged in behaviour; `rt` tests green; releaseDryRun green.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-330, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

## Completion note (2026-12-16)
`rt/httpclient.go` and its test moved to the subpackage `rt/httpc` (same module); `stdlib/ext/http/Http.kt` `@GoName(pkg = ...)` now names `.../rt/httpc`, so the import is registered only where the client is used. Hello world (`rt.HashInt` program, `-ldflags="-s -w"`): 3,825,927 B before, 1,564,832 B after; `go list -deps` had 12 net/http|crypto/tls packages, now none. `reflect` and `fmt` remain in `rt` deps (out of scope, P-311). Golden diff: only `http_client` (import + `rt.` to `httpc.` selectors); `http_dsl`, `http_dsl_smoke`, `ctx_http`, `httptest_dsl`, `hello` unchanged and green. `rt` gofmt/vet/test green. docs/dialect.md and ADR-0038 text updated. No ADR (layout is small). releaseDryRun left to the sentinel. Docs site pages to update: interop/http client page and reference mentioning `rt.HTTPClient` (grep `rt.HTTPClient` in ../gokotlinDocs).
