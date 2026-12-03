# Handoff 2026-12-02: POC complete, v0.2 tooling and debugging next

Read CLAUDE.md first. This file records the state at commit `d5e7104` and later: what is done, what waits for the owner, what to do
next and the traps found on the way. The tickets are still the contract. This file only points at them.

## State

- **0.1.0 POC (M0-M3) is implemented**: every S0-S5 ticket is done, plus S8-01/02/03/08 and R-01 (README, dialect.md coverage, open-question
  triage). The tag is **not** created: `git tag -a v0.1.0-poc -m "gokotlin 0.1.0 POC"` is the owner's step (README "Release").
- Gate, all green at handoff: `mise exec -- ./gradlew check :stdlib:checkStdlib :cli:test e2eTest` (143 golden + debug cases, 4 e2e
  projects, CliTest, DebugTest with dlv 1.27.2), `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)`,
  `(cd bind && go vet ./... && go test ./...)`.
- Findings: `docs/open-questions.md` Q1-Q176, every row has a Disposition (R-01). Post-POC work is grouped as titles-only tickets P-01..P-13.
- ADRs 0001-0011. The newest: 0009 Go binding stubs, 0010 IDE analysis model (+ the S8-04 amendment), 0011 IDE debugging.

## Tooling that exists now

| Piece | Where | Notes |
|---|---|---|
| `gokt build / run / stubs / debug` | `cli/` (`installDist` → `cli/build/install/gokt/bin/gokt`) | needs `java` on PATH or `JAVA_HOME` (mise does not set it outside the repo) |
| Multi-package output | S8-02 | Kotlin package `a.b` → `gen/a/b`; cross-package extension of open classes is a diagnostic (Q174) |
| IDE analysis (no plugin) | `:ide-*` Gradle modules, ADR-0010, `docs/ide.md` | analysis-only: stdlib/src as the only stdlib, `-no-jdk`, generated `go.*` stubs; `./gradlew ideStubs` then Gradle sync; per-case golden/debug modules (S8-04), `tests/golden/<case>/<case>.kt` |
| Debugging | `gokt debug --break File.kt:N` (S8-08), `./gradlew goktDebug -Pproject=... -Pbreak=...`, `.run/` attach config | headless Delve on 127.0.0.1:2345, absolute `//line`, `-N -l` |
| Run configs | `.run/*.run.xml` | goldenTest one case, e2eTest, ideStubs, gokt run/debug io_writer, Go Remote attach |

## Debugging: what the owner verified, what is missing

Verified in GoLand on 2026-12-02 (ADR-0011, Q175):

```mermaid
flowchart LR
  A["gokt debug --break Main.kt:20"] --> B["Delve headless :2345"]
  B --> C["Go Remote attach (Go plugin)"]
  C --> D["stop opens Main.kt:20, highlighted"]
  C --> E["locals + frames work"]
  F["gutter click in .kt"] -. "no breakpoint (DlvBreakpointType: GoLanguage only)" .-> B
```

- The owner wants **one IDE** (IntelliJ) with full debugging. Short term: install the JetBrains **Go** plugin in IntelliJ Ultimate and use
  the Go Remote attach there.
- Full integration is two tickets:
  - **S8-09**: the IntelliJ plugin base, a `.kt` line breakpoint type sent to Delve as `file.kt:line`, Run / Debug on `fun main`
    (`gokt debug` + auto attach). It depends on S8-06 in the index. **Proposed, not yet confirmed by the owner**: drop that dependency and
    detect gokotlin modules from the ADR-0010 `:ide-*` setup, so S8-09 can start before the Gradle plugin.
  - **S8-11**: the complete debugger. Conditional / hit-count / logpoint / method / exception breakpoints, lambda breakpoints, validation of
    unmapped lines, step filters (skip `rt`, try closures, `initBase`), Kotlin frame names, variable renderers (hide `_t<n>`, `this`,
    nullable boxes, Lazy, lists, enums), Go-syntax evaluation with a hint.
- Key open design question for S8-09/S8-11: reuse the Go plugin's `DlvDebugProcess` or write our own Delve JSON-RPC client. The custom
  breakpoint types, step filters and renderers may need our own client. Check the Go plugin's extension points first.

## Waiting for the owner

1. **S8-04 GUI check** (`docs/ide.md`, "Manual verification of the golden / debug modules"): sync time of 157 modules (Q176),
   `go_iface_writer` and `args` side by side without red code, an error only in its own file. Then close S8-04.
2. **S8-05 decisions**: the real GitHub org (Go module path, T8 is a placeholder `github.com/CaspianVahagn/gokotlin`) and the Gradle plugin ID
   (`io.github.<user>.gokotlin` or an own domain). S8-06, S8-07 and S8-10 are blocked on these.
3. **S8-09 dependency**: confirm dropping S8-06 from it (see above).
4. **POC tag** when satisfied.

## Next work, in order

| Order | Ticket | Needs owner? |
|---|---|---|
| 1 | S8-09 IntelliJ plugin base | only the dependency confirmation; GUI checks in a sandbox IDE (`runIde`) |
| 2 | S8-11 complete debugger | GUI checks at the end; scripted Delve tests carry most of the evidence |
| 3 | S8-05 → S8-06 → S8-07 → S8-10 | S8-05 answers first |
| later | P-01..P-13 | refine each titles-only ticket before starting |

## How the work was run

- Chunks of about 4 tickets through the `implementation-sentinel` skill. Drones (haiku) handled the S2-S4 follow-ups. Scouts (sonnet) handled
  new subsystems: stubgen, Go calls, CLI, e2e, IDE. A drone escalated the CLI/e2e chunk without editing anything, and a scout redid it.
  Route anything that adds a Gradle module or a new subsystem to a scout.
- One review round per chunk: read the diff, re-run the gate, push back once with concrete findings. Commit after each accepted chunk
  (`<IDs> <summary>` + the Co-Authored-By line, see git log).
- Agents leave a ticket in `tbd/` with a progress note when a criterion is unmet. GUI-only criteria are "pending user verification" with
  exact steps, and the owner's answer closes them.

## Traps found on the way

- **IntelliJ "Configure Kotlin in project"** edits the root build. It adds `kotlin("jvm") version ...` next to the catalog alias
  ("Plugin ... was already requested") plus `jvmToolchain(8)`. Refuse it, or `git restore` the three build files. Gradle JVM must be the
  mise Temurin 25.
- **IDE probe**: `./gradlew -PideProbe :ide-<module>:compileKotlin` and count `e: file:` lines. The JVM-backend failure
  "ClosedRange not found" afterwards is expected. Probing many modules: `--max-workers=3 -Pkotlin.daemon.jvmargs=-Xmx4g`, or the Kotlin
  daemon runs out of heap and leaves `java_pid*.hprof` files at the root (delete them).
- **Numbering**: Q rows and ADR numbers are taken by whichever agent finishes first. Check the last row / file before writing. The scope ADR
  of S8-05 is "next free number" (0011 went to debugging).
- **Untracked ticket files** cannot be `git mv`ed. Add them first.
- `docs/release.md` is reserved for S8-10. The POC tag steps live in the README.
- Golden cases now live in directories (`tests/golden/<case>/`). `-Pcase=<name>` is unchanged; the plan file still names old flat paths
  (historical).
