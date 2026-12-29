# 00 · Decisions

Goal: gokotlin **0.1.0 POC** = milestones **M0–M3** of `gokotlin-implementation-plan.md` (pipeline, Kotlin feel, real programs, consuming Go libraries).
Dialect rules D1–D22 of the plan §2 are locked and not repeated here.

Status: `DECIDED` = stated by the user · `PLAN` = fixed by the implementation plan · `ASSUMED` = chosen by Claude, revisit in [open questions](../open-questions.md).

## Scope

```mermaid
flowchart LR
  subgraph POC["0.1.0 POC (in scope)"]
    S0[S0 Pipeline] --> S1[S1 Core language]
    S1 --> S2[S2 Inline stdlib]
    S1 --> S3[S3 Type system]
    S3 --> S4[S4 Exceptions]
    S0 --> S5a[S5.1-5.2 gokt-bind]
    S3 --> S5b[S5.3-5.5 Go interop]
    S4 --> S5b
    S5a --> S5b
    S5b --> CLI[S8.1-lite gokt build/run]
  end
  subgraph LATER["after POC"]
    S6[S6 Export to Go]
    S7[S7 Concurrency]
    S8[S8 full tooling]
    S9[S9 Hardening]
  end
  POC -.-> LATER
```

## Decision table

| # | Topic | Decision | Status |
|---|---|---|---|
| T1 | POC scope | M0–M3 (S0–S5 + minimal CLI); **v0.2 adds tooling** (Gradle plugin, `gokt init`, debug/IntelliJ, publishing), still out: S6, S7, S9 ([ADR-0022](../adr/0022-v02-tooling-scope-and-identifiers.md)) | DECIDED |
| T2 | Kotlin compiler | 2.5.0 (since P-514, 2026-12-29; 2.4.21 before), `kotlin-compiler-embeddable`, pinned in `gradle/libs.versions.toml` | DECIDED |
| T3 | Frontend feeding | klib vs in-process decided by spike S0-01 → ADR-0001 | DECIDED |
| T4 | Build | Gradle Kotlin DSL, version catalog, wrapper committed | DECIDED |
| T5 | JDK | 25 (toolchain) | DECIDED |
| T6 | CI | none for POC; `./gradlew check` + `./gradlew goldenTest` locally is the gate. From v0.2: **Woodpecker CI on the owner's Raspberry Pis** (self-hosted, linux/arm64) as the release gate, no GitHub Actions (ADR-0022) | DECIDED |
| T7 | Go toolchain | Go 1.26 or newer, tested on 1.26 and 1.27 (`go 1.26` in go.mod, ADR-0034, P-50); x/tools v0.53.0; Delve v1.27.x | ASSUMED (local go1.27.2, latest 1.27.4); range amended by ADR-0034 |
| T8 | Module path | `github.com/CaspianVahagn/gokotlin/{rt,bind}` (ADR-0022; the placeholder `github.com/gokotlin/gokotlin` is replaced by S8-14 / S8-15) | DECIDED |
| T9 | Repo | single git repo on GitHub `CaspianVahagn/gokotlin` (https://github.com/CaspianVahagn/gokotlin), `go.work` for `rt` + `bind` | DECIDED |
| T10 | Compiler language | Kotlin/JVM, JUnit 5 for unit tests | PLAN |
| T11 | Kotlin internals isolation | FIR/CLI/pipeline APIs only in `:compiler:frontend-bridge`; IR API allowed in `:compiler:backend` | ASSUMED |
| T12 | Go formatting | emit via own printer, then `gofmt` binary (`go/format` not callable from JVM) | ASSUMED |
| T13 | Bind tool | Go, `golang.org/x/tools/go/packages` + `go/types`, JSON schema v1 | PLAN |
| T14 | Bind ↔ compiler transport | JSON files on disk, cached under `build/gokt/bind/` | PLAN |
| T15 | Generated stubs | real `.kt` files under `build/gokt/bindings/` | PLAN |
| T16 | Debugger | Delve via `//line` directives | PLAN |
| T17 | Sequences (S2.8) | out of POC; in scope since P-06 (ADR-0023: `Sequence<T>` is `iter.Seq[T]`) | DECIDED |
| T18 | Channels / `select` (S5.4) | in POC (needed for interop acceptance), goroutine `go {}` only, no structured concurrency | ASSUMED |
| T19 | CLI | `gokt build` / `gokt run` only; no `gokt.yaml`, convention dirs | ASSUMED |
| T20 | Ticket workflow | `tickets/tbd` → `tickets/done` with completion note | DECIDED |
| T21 | Top-level property init order | Go dependency order, not Kotlin textual order (documented in dialect.md, S1-09) | DECIDED |
| T22 | Maven group ID / repository | JVM artifacts on **JitPack during alpha**; Maven Central + Gradle Plugin Portal after alpha (S8-16): `com.github.CaspianVahagn.gokotlin:<module>:vX.Y.Z`, built from the git tag; `io.github.caspianvahagn` is the group of the local build only (ADR-0022, JitPack amendment) | DECIDED |
| T23 | Plugin IDs | Gradle plugin `io.github.caspianvahagn.gokotlin`, IntelliJ plugin `io.github.caspianvahagn.gokotlin` (ADR-0022) | DECIDED |
| T24 | Version model | lockstep: one version for compiler, stdlib, rt, bind, Gradle and IntelliJ plugin; Go tags `rt/vX.Y.Z`, `bind/vX.Y.Z`; pinned Kotlin version as release metadata (ADR-0022) | DECIDED |

**T2 with Kotlin 2.5 (P-514, owner, 2026-12-28).** Language level 2.5 with two differences to Kotlin's defaults: `FullValueClasses` is on (ADR-0055) and `IntrinsicConstEvaluation` is off (it computes
unsigned constants with 32 bits, P-804). A value class with several properties is read by name with `( )`, as in Kotlin 2.5, with a warning of ours where the order differs. `@JvmInline` and
the other annotations of `kotlin.jvm` are allowed, have no effect and give a warning (ADR-0069). Changed internals: ADR-0001, amendment P-514.

## Rejected alternatives

| Rejected | Reason |
|---|---|
| Full v0.1 (M0–M6) as POC | export, coroutines, tooling double the scope before the core is proven |
| M0–M2 only | user wants Go-library consumption proven in the POC |
| CI (GitHub Actions) | POC: local runner only; v0.2: the owner runs Woodpecker CI on own hardware (ADR-0022) |
| JDK 21 | user chose JDK 25 |
| Maven / Amper | Gradle has first-class Kotlin compiler embedding precedent |
| Calling `go/format` through a Go helper process | `gofmt` binary is always present with the Go toolchain |
| Generating Go via text templates | no positions for `//line`, no structural guarantees |
| `Int` = `int32` | D1 locked; only reopened via the fallback ADR if S0-09 fails |
