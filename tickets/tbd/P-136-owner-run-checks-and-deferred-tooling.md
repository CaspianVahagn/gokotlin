# P-136 · Owner-run checks and deferred tooling follow-ups

| Field | Value |
|---|---|
| Stage / WP | post-POC, open-questions triage 2026-12-08 (split from P-134) |
| Depends on | — |
| Route | owner (manual checks and decisions); follow-ups are new tickets |
| Spec | docs/open-questions.md (Q171, Q176, Q177, Q179, Q189, Q222, Q229, Q246, Q318, Q319, Q354, Q390, Q391, Q392, Q393, Q394, Q398, Q421), [docs/ide.md](docs/ide.md), [docs/release.md](docs/release.md), [docs/ci.md](docs/ci.md) |

## Goal
Keep the rows that wait for a manual check or a decision by the owner in one place, with exact steps, so each can be closed in one sitting. Agent work that a check or decision turns up becomes its own ticket.

## How to use this ticket
Work through blocks A to E in any order. Each step says what to run, what "pass" looks like, and where to write the result. When a block is done, set its Q rows in `docs/open-questions.md` to `resolved (P-136, <date>)` or to the finding, and tick the block below. Anything that fails: write the symptom into the Q row and tell the sentinel; it becomes a new ticket (do not fix it here).

Preparation (once): `cd ~/development/kotlin/gokotlin && mise exec -- ./gradlew :cli:installDist ideStubs` and `mise exec -- ./gradlew -p intellij-plugin buildPlugin`; install `intellij-plugin/build/distributions/*.zip` in IntelliJ IDEA 2026.2.x (Settings | Plugins | gear | Install from disk), restart.

## A. IntelliJ editor and sync (Q171, Q176, Q189) — about 30 min
- [ ] A1 (Q171) Fresh clone, follow `docs/ide.md` § "Manual verification (pending user verification, S8-03)" steps 1-6. Pass: no red in `tests/e2e/io_writer/.../Main.kt`, `stdlib/src/kotlin/String.kt` and `Lazy.kt`; the `val w: Int = Upper(out)` error shows. Fail signal: errors about `CharSequence!` / `Iterator` in `String.kt` = the IDE put the JDK on the module. Record: Q171 + S8-03 ticket.
- [ ] A2 (Q176) After A1, `./gradlew ideStubs`, then Gradle sync; time it (status bar "Sync finished in ..."). Then `docs/ide.md` § "Manual verification of the golden / debug modules (S8-04)" steps 1-5. Also note IDE memory after indexing (Help | Diagnostic Tools | Activity Monitor, or the memory indicator). Pass: sync < 2 min, heap < 3 GB, no red. Record sync time + heap in Q176. If too slow, say so: the agent fix is "share the stdlib as one module" (new ticket).
- [x] A3 (Q189) Open any gokotlin file in a project module with `<No SDK>`: is the "Project JDK is not defined / Setup SDK" banner shown? Decide (see E3). **Owner 2026-12-11: yes, still shown; split out to P-223.**

## B. IntelliJ plugin: run markers, breakpoints, debugger (Q177, Q179, Q246) — about 30 min
- [ ] B1 (Q177) Open `tests/debug/debugger_tour/debugger_tour.kt`. Check: (a) the gutter next to `fun main` shows **one** run marker, and Run starts `gokt` (not a JVM); (b) a gutter click sets a **gokotlin** line breakpoint (View Breakpoints Ctrl+Shift+F8: category "gokotlin line", not "Kotlin line"); (c) is the "Configure Kotlin in project" banner visible? Record a/b/c in Q177 (screenshot welcome).
- [ ] B2 (Q246) Debug `debugger_tour.kt` and walk the table in `docs/debugging.md` § "IntelliJ debugger": line + conditional (`i == 3`) + hit count + log point + exception breakpoint (View Breakpoints, "+", gokotlin Exception) + Step Into/Over/Out stay on `.kt` lines + Variables show Kotlin names, no `_t<n>` + the goroutine list shows coroutines. Pass: every row behaves as its "How" column. Record failing rows only, in Q246.
- [ ] B3 (Q179) Nothing to click: decide whether `./gradlew -p intellij-plugin test` keeps running against your local IntelliJ install (`local(...)`, today, offline, fast) or against a downloaded platform (`-PplatformPath` / marketplace, reproducible on CI, network). Recommendation: keep local, document it. Record the choice in Q179.

## C. CI on the Raspberry Pi (Q390, Q391, Q392, Q393, Q394, Q398, Q421) — one push + one night
Setup per `docs/ci.md` § Runner (agent `WOODPECKER_MAX_WORKFLOWS=1`, cache volumes).
- [ ] C1 Push `master` (or re-run the last pipeline). In the Woodpecker UI, open the gate pipeline and record:
  - total time and the build step's Gradle summary line `N actionable tasks: X executed, Y from cache` (Q390; budget 30 min, if over: say which step was slowest);
  - in the `toolchain` step log the value of `echo $CI` (add `echo CI=$CI` once if not printed) (Q391);
  - the goldens step: did the 5 debug goldens (Delve) PASS on arm64? If FAIL, copy the first diff (Q392);
  - during the first uncached build, on the Pi: `ps -eo args | grep -o 'KotlinCompileDaemon.*-Xmx[0-9a-z]*'` shows `-Xmx2g` (Q393);
  - the image digest pulled for `golang:1.27.2-bookworm` (top of each step log) and that the `gofmt` / `go vet` steps pass (Q394).
- [ ] C2 (Q398) Woodpecker | repository settings | Cron: add a job named exactly `nightly`, schedule `0 2 * * *`, branch `master`. Next morning check the nightly pipeline ran (gradle-plugin, release-dry-run green). Record date in Q398.
- [ ] C3 (Q421) In the same nightly (or trigger `matrix.yaml` manually): the Go 1.26 matrix job passes; record its time and the image tag `golang:1.26.11-bookworm` digest (Q421).

## D. Other platforms for the native launcher (Q354) — optional, needs a Mac / Windows box
- [ ] D1 macOS (arm64): download `gokt` for darwin-arm64 from the latest GitHub pre-release (or `GOOS=darwin GOARCH=arm64 go build ./gokt`), run `gokt setup` on a machine without Java: the JDK lands in `~/.gokt/jdk/temurin-25/Contents/Home`; `gokt doctor` is green; `gokt init /tmp/x && cd /tmp/x && gokt run` prints `HELLO, GOKOTLIN`.
- [ ] D2 Windows (amd64): same with `gokt.exe` in PowerShell; additionally press Ctrl+C during `gokt run` of a long program: the program ends and `gokt` exits without a stack trace.
- Record per OS pass/fail in Q354. Not available: leave Q354 open, say "no hardware".

## E. Decisions only you can make
- [ ] E1 (Q318, Q319) **`gokt serve` per-user warm compiler daemon** (ADR-0032 § owner decision 2). Today: `goktRun`/`goktDebug` and the shell `gokt` start a cold JVM per call (about 1-2 s); the warm worker lives only inside a Gradle daemon (up to 2 GB per daemon, 15 min idle exit). Options: (a) build it: one daemon per user on a unix socket, shared by shell, launcher and Gradle, auth by socket permissions, version handshake (scout ticket, about 1-2 days); (b) drop it, document the cold start, keep the Gradle worker; (c) defer until a user complains. Recommendation: (c), revisit after the beta. Record the choice in ADR-0032 (one "Decision (P-136, date)" paragraph) and in Q318/Q319.
- [ ] E2 (Q229) **Lockstep version of the IntelliJ plugin.** `intellij-plugin/gradle.properties` has `pluginVersion=0.1.0`, the rest is `gokt.version` (0.2.0-alpha.N). Options: (a) the plugin reads `gokt.version` from the root `gradle.properties` (one number, agent change, small); (b) keep a separate plugin version. Recommendation: (a). If (a), the sentinel tickets it.
- [x] E3 (Q189) **"Setup SDK" banner** (after A3): (a) ignore it, document in `docs/ide.md`; (b) agent ticket: a gokotlin SDK type without classes so the check passes; (c) file a JetBrains request. Recommendation: (a) now, (b) if it bothers you daily. **Decided 2026-12-11 (owner): (b), ticket [P-223](../done/P-223-gokotlin-sdk-type-no-setup-sdk-banner.md).**
- [ ] E4 (Q222) Release owner steps that are still open in `docs/release.md` § "First release: owner steps": license choice + `LICENSE` + POM `licenses {}` (Q221), and the "real release" row. Decide the license (e.g. Apache-2.0, matching Kotlin) and tell the sentinel; the edit itself is agent work.

## Scope
- in: the checks and decisions above, written down where each step says.
- out: any code change a check or decision turns up (a new ticket per finding, created by the sentinel).

## Acceptance criteria
- [ ] every listed Q row is resolved, carries the recorded finding, or is explicitly left open with a reason ("no hardware")
- [ ] the `gokt serve` decision is recorded in ADR-0032 (E1)
- [ ] follow-up tickets exist for every failed check and every "build it" decision
- [ ] Definition of Done (CLAUDE.md) satisfied (docs only)

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
