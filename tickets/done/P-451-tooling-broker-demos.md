# P-451 · Tooling from the broker demos: `gen/` kept on a failed build, external test packages for fixtures, unresolved `go.` import hint, `bind.nonNull` additions, docs of struct results on hot paths

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, sample-app findings: broker demos nats-gokt / gokt-mqqt, 2026-12-23) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (sections named below) |

## Goal
Fix the tooling papercuts the two demos hit.

## Scope
- in:
  - MQ-020: a failed `gokt build` removes `gen/` (gofmt, vet and the IDE lose every package). Generate into a staging directory and swap it in on success, so the last good `gen/` stays.
  - MQ-008: a test of package `a` cannot use a fixture package that imports `a` (Go import cycle; every Kotlin test is compiled into `package a`). Generate a test file that only uses the public API of the package as an external test package (`package a_test`), or offer an opt-in; the diagnostic already names the cycle.
  - NG-011: `import go.github.com.nats_io.nats_go.connect` (wrong for the module `github.com/nats-io/nats.go`) says `Unresolved reference 'github'`; name the Kotlin package of the module in the hint (as P-180 did for `kotlin` names).
  - NG-006: add `net.Pipe` (both results) and the field `net/http.Response.Body` to the built-in `bind.nonNull` (Go doc guarantees non-nil).
  - NG-016 (by design, ADR-0055): docs: a Kotlin function returning a Go struct (`time.Time`) allocates per call (`rt.Ptr`); name the cost and the `inline` alternative in dialect.md (performance section) and the docs site.
- out: —

## Acceptance criteria
- [x] MQ-020: a test that a failing build leaves the previous `gen/` byte-identical.
- [ ] MQ-008: not implemented, split into P-453 (external test packages need naming and codegen changes); the workaround is documented in dialect.md.
- [x] NG-011 hint text in a golden diagnostic case.
- [x] The repro of every finding listed above compiles (or gets the documented diagnostic), MQ-008 excepted (P-453); golden cases where a compile shows the behaviour. The full `goldenTest` is the sentinel's.
- [x] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- MQ-008 may be large; split it into its own ticket if the external test package needs bridge work.
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.

## Completion note
2026-12-23.

- MQ-020: `Gokt.compile` writes into a staging directory next to `gen/` (`StagedGen`, `.gen-staging-<n>`, same depth so the `//line` paths do not change) and `gen/` gets the changed
  files (and loses the others) only after a successful compile; unchanged files keep their time (P-188). This is the JVM's compile, which the native `gokt`, `run`, `test` and the
  Gradle plugin all use; the launcher deletes nothing itself. An internal error of the compiler leaves the staging directory (the rejected Go). Not covered: the type check of
  P-426 runs on `gen/` after the compile, so Go that does not type-check (a compiler bug) does replace `gen/`.
- MQ-008: not done here, P-453 has the analysis (more than a day of naming and codegen work).
- NG-011: `GoModuleHint`: an unresolved `go.` import whose words are those of a `go.mod` requirement names that module's Kotlin package (both message forms).
- NG-006: `net.Pipe`, `net/http.Response.Body` in the built-in `bind.nonNull` (ADR-0048 amendment). `resp.body!!` then gives one check, not two. Seven goldens changed (also `concurrent_suspend_bridge`, `go_func_pass_through`, `test_subtest`; the first four:
  `concurrent_group`, `ctx_http`, `go_field_writes`, `httptest_dsl`; the check is `rt.NonNil(resp.Body, ..)`), the launcher's two `body!!` / `?.` are gone and `gokt/` is synced
  (`StubGen.go` changes by line numbers).
- NG-016: `docs/dialect.md` (the cost of a Go struct result and the `inline` alternative).
- Deviations: MQ-008 as above. Behaviour change: a user's `resp.body == null` test is now a warning, and a nil `Body` (a `Response()` built in Kotlin) throws at the read.
- Tests: `CliTest` (byte-identical `gen/` after a failed build, 45 tests), `CompileMainTest`, `DependenciesTest`, `NativeGoktTest`, `StubGeneratorTest`, `ImportDiagnosticsTest`,
  golden `go_import_module_hint`, `launcherCheck`. The full gate is pending at the sentinel.
- Demo workaround sites: `nats-gokt/gokt.yaml:17,18` (NG-006), `nats-gokt/src/main/kotlin/natsgokt/server/Server.kt:171` (NG-016, stays: by design). NG-011 and MQ-020 have none;
  the MQ-008 sites (`gokt-mqqt` `TestClient.kt:3`, `AclTest.kt:3`) stay until P-453.
