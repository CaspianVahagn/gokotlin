# S5-10 · e2e: http_server, third_party uuid, `io.Writer`

| Field | Value |
|---|---|
| Stage / WP | S5.5 (plan) |
| Depends on | S5-08, S8-01 |
| Route | drone |
| Spec | docs/spec/06-go-interop.md#flow, #kotlin-class-implementing-a-go-interface; docs/spec/07-test-harness-and-cli.md#gokt-build--gokt-run-s8-01-lite |

## Goal
End-to-end projects proving a Kotlin HTTP service, a third-party module and a Kotlin `io.Writer` work through `gokt build/run`.

## Scope
- in: `tests/e2e/http_server`: `http.handleFunc("/hello") { w, r -> ... }` + `http.listenAndServe`; assertion by a Go test file (httptest-style, hits the handler or a started server on a free port) checking status and body
- in: `tests/e2e/third_party`: requires `github.com/google/uuid`, prints a parsed/generated-and-validated value deterministically (e.g. `uuid.parse` of a constant, version check)
- in: `tests/e2e/io_writer`: Kotlin class as `io.Writer` into `fmt.Fprintf`, stdout compared
- in: e2e runner target invoking `gokt build` per project (`./gradlew e2eTest`, see Q10) and then `go test ./...` / compare with `expected.out`
- out: json e2e (S5-09); long-running servers in CI beyond the test

## Deliverables
- `tests/e2e/http_server/{go.mod,go.sum,src/main/kotlin/...,server_test.go}` (new)
- `tests/e2e/third_party/{go.mod,go.sum,src/main/kotlin/...,expected.out}` (new)
- `tests/e2e/io_writer/...` (new)
- e2e runner task in Gradle / `tests/runner`

## Acceptance criteria
- [x] `./gradlew e2eTest` runs the three projects (plus json) and prints a PASS/FAIL/SKIP table; non-zero on FAIL
- [x] http_server: Go test asserts `GET /hello` body/status; server uses ephemeral port; `go test -race` clean
- [x] third_party: output matches `expected.out`; go.sum committed; works offline from the module cache (or documented network need as SKIP)
- [x] io_writer: output matches
- [x] `./gradlew goldenTest`, `cd bind && go test ./...`, `cd rt && go test ./...` still pass
- [x] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Pitfalls: port collisions (use `:0`); handler goroutines and races; network access for uuid fetch: vendor or pre-populate GOFLAGS=-mod=mod cache, SKIP with clear message if unavailable; `gen/` ignored (Q8).
- Each project follows the 07 project layout: `go.mod` requiring `gokotlin/rt`, replace directive to local rt.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->

## Completion note
- Date: 2026-12-02
- Summary: `tests/runner/.../E2eRunner.kt` + root `./gradlew e2eTest` (`-Pcase=<name>`, GOPROXY=off, PASS/FAIL/SKIP table, non-zero on FAIL; SKIP when a required module is not in the module cache); projects `tests/e2e/{http_server,third_party,io_writer,json}`: http_server is a Kotlin library `package server` (`NewMux()`) tested by `server_test.go` with httptest and a `:0` listener under `go test -race`; third_party prints uuid values against `expected.out` (go.sum committed); io_writer reuses the golden `go_iface_writer`. `gen/` and `build/` of the projects are gitignored.
- Deviations from ticket/spec (+ ADR link): the http_server project does not call `listenAndServe`: the handler is a library function so that the Go test can use httptest on an ephemeral port; handler writes with `w.write(bytes)` because the `ResponseWriter` stub is not an `io.Writer` (Q168).
- Findings / open questions added to docs/open-questions.md: Q168
- Verification: `./gradlew check :stdlib:checkStdlib`, `:cli:test :cli:installDist`, `./gradlew e2eTest`, `cd rt && gofmt -l . && go vet ./... && go test -race ./...`, `cd bind && go vet ./... && go test ./...`: all green.
