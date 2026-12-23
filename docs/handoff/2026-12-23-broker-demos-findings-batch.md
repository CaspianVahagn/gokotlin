# Handoff 2026-12-23: broker demos done; findings batch P-441..P-451 ready to start

Status: **planned, not started.** The tickets are committed on master (ff648ab2, not pushed). No agent has run on them yet.

## Owner order (2026-12-23)

1. Fix every ticket of the batch P-441..P-451.
2. Run the full gate.
3. Update the previous projects (see "Sample projects" below).
4. The owner releases (expected `0.18.0-alpha`, `version_bump_release.sh`).
5. After the release, remove the workarounds in the two broker demos (`nats-gokt`, `gokt-mqqt`) and bump them to the new version.

## Where things stand

- **Demos.** `~/development/gokotlin/nats-gokt` and `~/development/gokotlin/gokt-mqqt`, both on v0.17.0-alpha, `git init` only and nothing committed.
  - Plans: `demo_<app>_gokt_plan.md`. Tickets: NG-01..05 and MQ-01..05, all done and accepted. Findings: `docs/gokotlin-findings.md`. Handoffs: `docs/handoff/`.
  - Parity: nats-gokt 25/0 against nats-server v2.15.4; gokt-mqqt 31/6/0 against mochi-mqtt v2.7.9.
  - Idle-machine benches have run. Results are in each project's `results/throughput.txt`, `pprof-*.txt` and `loc.txt`.
  - Both READMEs still show their result tables as "pending idle-machine run".
- **Findings.** 36 negative findings became P-441..P-451. The index section is "Broker demo findings" in `tickets/README.md`, ordered by priority.
  - MQ-009 became Q1127, an owner decision.
  - NG-016 is by design under ADR-0055; only its docs part is in P-451.
- **Tree copies.** `../gokotlin-laneA` and `../gokotlin-laneB` are rsync copies of master at ff648ab2, without `build/`. They are ready for two agents; refresh them with rsync if master moves on.

## Suggested routing (max two agents at a time, one per copy, targeted tests only)

| Lane | Tickets (in order) | Agent | Why together |
|---|---|---|---|
| A, `../gokotlin-laneA` | P-441, then P-442, then P-443 | major | binder and Go conversions (stub generator, `GoCalls.kt`, `GoInterfaces.kt`); P-443 depends on P-442 |
| B, `../gokotlin-laneB` | P-445, P-447, P-448, P-450 | major | naming, codegen and lowering bugs (`GoNames.kt`, `IrToGo.kt`, `lower/`); P-448 depends on P-447 |
| C, after A or B finishes | P-444, P-446, P-451 | scout | data class members, naming and JSON tags, tooling (driver, CLI) |
| D, alongside C | P-449 | drone | stdlib only (`stdlib/src`, `stdlib/ext/concurrent`, `kotlin.test`) |

Agent rules (from memory):
- In a copy, commit each ticket locally, one commit per ticket. The sentinel ports the commits to master with `git format-patch` / `git am` after review.
- Agents do not edit or publish `../gokotlinDocs`. They report the docs edits instead, and a drone applies them in the main tree at the end of the batch.
- Agents run only the goldens for what they changed (`-Pcase=`) and the unit tests of touched classes. No `./gradlew --stop`.
- The sentinel runs `./gradlew goldenTest` after porting each lane, and the full gate once at the end.
- If P-446 needs a naming decision (ADR-0047 amendment), the agent writes the proposal and stops for the owner.

## Suggestions per ticket

- **P-445 (silently wrong, first).** The exported-name rule is in `compiler/backend/.../codegen/GoNames.kt` (D22).
  - Mangle a Kotlin member whose Go name would be `String`, `Error`, `GoString`, `Format`, `MarshalJSON`, `UnmarshalJSON`, `MarshalText`, `UnmarshalText`, `Unwrap`, `Is` or `As`, unless it overrides a bound Go interface method or is `toString`.
  - Before choosing the mangled form, grep genki, goktmark, gokt-realword, eva and `launcher/` for members with those names.
  - Release note: breaking.
- **P-441 (blocker).**
  - The `xResult` twins come from the stub generator (`compiler/driver/.../stubgen/`; see `StubGeneratorTest.kt`).
  - When a twin passes a function-typed parameter on as a value, give it `noinline`, or emit the twin non-inline. Typealiases of function types such as `MsgHandler` count too.
  - Interface methods: twins as extension functions on the interface.
  - `math/rand/v2` `N`: declare the type parameter with its constraint, or leave `N` out with a `// gokt-bind: left out` comment.
  - Robustness: compile the stub, and drop any declaration that fails with a comment, so one bad declaration cannot break a whole package.
  - Check with the NG-012 repro (`import go.github.com.nats_io.nats.go.newMsg`). It fails on 0.17.0-alpha with "Illegal usage of inline parameter".
- **P-442.** `GoCalls.kt` holds both "has no conversion to Kotlin yet" and "a pointer to the Go uint32 has no Kotlin form".
  - Setting a `*uint32` field takes the address of a fresh temporary (`_t1 := uint32(v); p.F = &_t1`).
  - A `*time.Duration` result converts like `*int64`.
  - A named slice result converts like the named type the stub already declares.
  - The stub must never show a property that cannot be set.
- **P-443.** The `MutableList` view of a Go slice field (`DerefAll` in `GoCalls.kt` / `GoInterfaces.kt`):
  - `add` / `add(i, v)` / `set` / `addAll` dereference struct elements;
  - a lambda element gets the same func adapter as a func parameter (search for the adapter used by `addOnPublishReceived`).
- **P-447.**
  - NG-015: the `group` lowering in `stdlib/ext/concurrent/Concurrent.kt` / its intrinsic declares `g`. Use a `_t<n>`-style name or rename on collision, and check every DSL that declares Go variables.
  - NG-009: a safe-call `toString()` of a Go interface value goes through `.(any)`. Use the interface's own `String()` when the interface has it.
  - NG-001: the "identity comparison" diagnostic is in `IrToGo.kt`. Allow `any(a) == any(b)` for type parameters bound to reference types, and decide and document what happens for value types.
  - MQ-006: `Dot?` of an `object`.
- **P-448.** All four repros are in the findings files. Start with NG-010 (default-argument inlining, `lower/DefaultArgsLowering.kt`) and MQ-013 (`Unit?` tail, `ReturnableBlocks.kt`).
- **P-450.**
  - MQ-012: `lower/ReturnableBlocks.kt` makes the `for { … break }`. When the returnable block is the tail of the caller, or its result is unused and nothing follows that the return skips, emit a guard `if`.
  - MQ-019: the hoisting is P-232, in `lower/ExpressionToStatementLowering.kt`. Reads of a `val` property of a parameter or of a local `val` need no temporary.
  - Expect golden diffs that make the Go shorter; review them, do not bulk-accept.
- **P-444.** Data class `hashCode` / `toString` of Go named number types use the underlying number; array members follow JVM Kotlin (content `toString` / `hashCode`, identity `equals`). Diagnostics must not name `kotlin.internal.ir`.
- **P-446.** NG-004 needs a rule. One proposal: an inline-only function has no Go symbol after inlining, so it never collides. Check how many DSL cases that already covers before changing the naming of exported functions. NG-007 is a tag-builder fix.
- **P-449.**
  - `days` in `gokotlin.concurrent`. Run `:stdlib:checkStdlibExt`, because `gokotlin.http` imports durations from there.
  - The rest goes in `stdlib/src/kotlin/{text,collections}`, `kotlin.test` and the atomics.
  - Keep new public overloads few: P-337 broke builder inference once (`sample-projects-in-gate`), so build goktmark after this one.
- **P-451.**
  - MQ-020: `gokt build` generates into a staging directory and swaps it in (`compiler/driver`, `cli/.../Main.kt`).
  - MQ-008 (external `_test` packages) may be large. Split it into its own ticket if it needs bridge work.
  - NG-006: `bind/internal/outparams/curated.go` / `StubClosure.kt` for `nonNull`.

## Full gate (sentinel, once, after all tickets are in; idle machine)

1. `./gradlew check` (goldens and `launcherCheck`; run `launcherSync` first if `launcher/` changed), then `:stdlib:checkStdlib :cli:test e2eTest`. Read the SKIP lines: a SKIP is a missing module cache, not a pass. Then `interopTest` and `-p gradle-plugin check`.
2. `rt` and `bind`: `gofmt` / `go vet` / `go test -race`.
3. `./gradlew releaseDryRun` (includes `leakTest`).
4. Sample projects with the tree compiler (`./gradlew :cli:installDist`):
   - Projects: goktmark, gokt-realword, eva-ui-task-manager, gokt-1brc, nats-gokt, gokt-mqqt.
   - Back up each `gen/` first and restore it afterwards.
   - Use `-modfile` with a `replace` of `rt` when the batch adds rt helpers.
   - Check gofmt, vet and build; parity where the project has it (goktmark 2150/0, nats 25/0, mqtt 31/6/0).
5. Docs:
   - Apply the reported docs edits to `../gokotlinDocs`.
   - Publish once with `(cd ../gokotlinDocs && NODE_USE_SYSTEM_CA=1 pnpm run publish)`.
   - Commit `documentation-static/`.
6. Release prep: move CHANGELOG `## Unreleased` under `## v0.18.0-alpha (date)`, with breaking changes first (P-445, possibly P-446), and write a handoff.

"Update previous projects" before the release means: build them with the tree compiler and fix any regression in gokotlin. After the release:
- bump them to the new version;
- remove the workarounds of findings the batch fixed (the `// NG-` / `// MQ-` tags, and also `// EV-` / `// MK-` where a ticket fixed one too);
- mark those findings fixed in each project's findings log.

## After the release: broker demos

- Bump plugin and `rt` to the release in both demos.
- Remove each fixed workaround at every tagged site, and set the finding's status to `fixed in v0.18.0-alpha (P-nnn), workaround removed`.
- Move the Go interop tests and the Go loadgen of nats-gokt to Kotlin once P-441 makes nats.go usable. That is the showcase goal; keep the Go loadgen only if Kotlin is slower in the bench.
- Re-run parity and the `-race` tests, then an idle-machine bench, and fill both README result tables.
  - NATS caveat for the README: nats-server stalls fast producers; nats-gokt has no producer flow control. Show the `nats bench` subscriber rate (1.85M vs 1.1M msgs/s at 128 B) and say what is not implemented.
  - MQTT caveat: the in-flight window is 64 against mochi's 8192 (QoS 2 ratio 0.80), and persistent publishing commits before each ack.

## Open (not part of the batch)

- `gokt-mqqt/scripts/bench.sh` exits 1 after a complete run. The summary block and the EXIT trap each return 0 when tested alone, so the cause is still unknown.
- The gokt-mqqt loadgen prints garbage latencies for the `retained` scenario (about 499,442 h).
- Suggestion for nats-gokt: producer flow control like nats-server's stall, so the pub/sub comparison is fair (a demo ticket NG-06).
- Q1127 (MQ-009): owner decision on `*T` scalar results.
- Not pushed: master (ff648ab2 and this handoff).
