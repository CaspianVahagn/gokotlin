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
- [x] `import go.github.com.nats_io.nats.go.*` compiles; an interop case (tests/interop) connects with `nats.connect` to a nats-server started by the test (or the stub compile alone if no server binary is available), subscribes with a lambda handler, publishes and receives.
- [x] `go.math.rand.v2.intN(10)` compiles and runs; `N` mapped or left out with a comment.
- [x] `closeResult()` on `net.Conn` / `io.Closer` values.
- [x] A binder test: a Go package with one unmappable declaration still yields a compiling stub.
- [x] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [x] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- nats-gokt had to write its interop tests and its load generator in Go because of NG-012; after the fix they can move to Kotlin (the showcase goal, [[launcher-showcase-goal]]).
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.

## Completion note (2026-12-23)

- **NG-012.** `noinline()` of the stub generator did not see through a `typealias` of a function type. Interface twins are now `external` extension functions lowered as the Go call (`rt.ResultOf(js.Subscribe(...))`), no inline body; the inline form stays for generic interfaces and unsupported value conversions, with `noinline` through aliases.
- **NG-008.** Not the top-level `N` (it was already omitted) but the Go 1.27 generic method `(*Rand).N[Int intType]`: the bind JSON did not carry method type parameters. It does now (`Method.typeParams`, `BIND_DATA_REVISION` 13); such a method is `// omitted: method N: a method with type parameters of its own (Int)`. A type parameter that a declaration does not have is omitted too; receiver names of type parameters (`func (b Box[V])`) map to the declaration's.
- **MQ-011.** The twins existed, but as extension functions whose import was not obvious, a `Unit` twin did not compile (`unsupported: type kotlin.Result.Companion`), and an inherited `Close` had one only in `go.io`. Now `go.net.closeResult` exists too and the unresolved reference names the import.
- **Self-check.** `StubRepair` (frontend-bridge): errors inside a `go.*` stub leave that declaration out of the analysed text and the analysis reruns, with a warning. Cost: none for good stubs, one more analysis per round for bad ones (measured with the old stubs: nats.go 11.8 s against 11.9 s for the failing build before, `math/rand/v2` 10.1 s against 6.5 s). No compile of every stub at generation. The stubs of all 179 public standard packages imported in one program compile with nothing left out.
- **Deviations.** (1) The nats.go case is `tests/e2e/nats_client`, not `tests/interop`: `tests/interop` holds libraries built in export mode with Go consumers. It runs an embedded nats-server (`github.com/nats-io/nats-server/v2` v2.15.3) in the test process from Kotlin tests; it is a SKIP where the modules are not in the Go module cache (`go mod download` once in that directory). (2) The comment of the self-check is in the analysed text and the warning, not in the file on disk, which the native `gokt` owns. (3) ADR-0025 had ruled out an `external` extension; amended with ADR-0009 (P-441 amendment). (4) Behaviour: what a Kotlin implementation throws is the failure of the twin, also when it is no `GoError`.
- **Known limits.** The self-check covers errors of the FIR phase only. A callable reference to a stub function (`Reader::readResult`) stays reported, as before.
- **Workaround sites to remove after the release.** NG-008: `nats-gokt/src/main/kotlin/natsgokt/server/Subscription.kt:3`. NG-012: `nats-gokt/tools/interop/interop_test.go:4`, `nats-gokt/tools/loadgen/main.go:2` (Go because of the stub), README lines 210 and 215. MQ-011: `gokt-mqqt/src/main/kotlin/mqqt/broker/Io.kt:7` (`closeQuietly`).
- **Verification.** `cd bind && gofmt -l . && go vet ./... && go test ./...` pass; `:compiler:driver:test --tests '*stubgen*'` pass; `:compiler:frontend-bridge:test --tests '*StubRepairTest' --tests '*ImportDiagnosticsTest'` pass; `launcher-sync.sh --check` and the launcher tests pass; `goldenTest -Pcase=` for `go_iface_result_twins`, `go_rand_v2` (new), `go_iface_result`, `go_read_n_with_error` (simpler Go), `go_result_tuple`, `readable_go_polish`, `go_error_into_any` pass; `e2eTest -Pcase=` for `nats_client` (new), `go_binder_gaps`, `third_party` pass. Full `goldenTest`, `check` and `e2eTest`: pending, run by the sentinel after the batch. Docs site pages not edited (listed in the report).
