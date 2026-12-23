# P-441 · Binder: stubs that do not compile make a whole Go package unusable (nats.go `Result` twins, `math/rand/v2` generics) + `Result` twins of interface methods

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, sample-app findings: broker demos nats-gokt / gokt-mqqt, 2026-12-23) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md (sections named below) |

## Goal
Every bound Go package compiles as a Kotlin stub; the official nats.go client and `math/rand/v2` become usable from Kotlin.

## Scope
- in:
  - NG-012 (**blocker**): the `xResult` twins of the methods of a Go interface are `inline` with a function-typed parameter (`cb: MsgHandler`, a typealias of `(Msg) -> Unit`) passed on as a value: "Illegal usage of inline parameter ... Add noinline". Mark such parameters `noinline` (or do not make the twin inline when it passes a lambda on). Repro: `import go.github.com.nats_io.nats.go.newMsg; fun main() { println(newMsg("a").subject) }` (re-checked by the sentinel on v0.17.0-alpha).
  - NG-008: `math/rand/v2`: the generic `func N[Int intType](n Int) Int` leaks its type parameter as `Int_` without declaring it; the whole package fails. Map it as a generic function with its constraint, or leave it out with a stub comment like other unmappable generics.
  - MQ-011: interfaces (`net.Conn`, `net.Listener`, `io.Closer`) get the `xResult` twins that structs have (`conn.closeResult()`), so a server can close a socket that another goroutine closed without a throw that ends the process in a `go { }`.
  - Robustness: one declaration that cannot be mapped must not make the package fail: a binder self-check (compile the stub; a declaration that fails is dropped with a `// gokt-bind: left out: <reason>` comment) or an equivalent gate.
- out: pointer / named-type conversions (P-442), slice element writes (P-443).

## Acceptance criteria
- [ ] `import go.github.com.nats_io.nats.go.*` compiles; an interop case (tests/interop) connects with `nats.connect` to a nats-server started by the test (or the stub compile alone if no server binary is available), subscribes with a lambda handler, publishes and receives.
- [ ] `go.math.rand.v2.intN(10)` compiles and runs; `N` mapped or left out with a comment.
- [ ] `closeResult()` on `net.Conn` / `io.Closer` values.
- [ ] A binder test: a Go package with one unmappable declaration still yields a compiling stub.
- [ ] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [ ] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- nats-gokt had to write its interop tests and its load generator in Go because of NG-012; after the fix they can move to Kotlin (the showcase goal, [[launcher-showcase-goal]]).
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.
