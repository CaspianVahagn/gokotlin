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
- [ ] MQ-020: a test that a failing build leaves the previous `gen/` byte-identical.
- [ ] MQ-008: the gokt-mqqt fixture layout (`src/testFixtures/kotlin/mqqt/testkit` importing `mqqt.codec`, used by `mqqt.codec` tests) works, or the opt-in is documented.
- [ ] NG-011 hint text in a golden diagnostic case.
- [ ] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [ ] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- MQ-008 may be large; split it into its own ticket if the external test package needs bridge work.
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.
