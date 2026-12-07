# P-102a · Launcher setup UI on huh: Kotlin DSL `gokotlin.tui` (forms, select / confirm / input / note, spinner, progress, Rosé Pine theme, plain mode)

(File name kept from the first draft; the Bubble Tea DSL it described moved to P-109.)

| Field | Value |
|---|---|
| Stage / WP | post-POC, part of P-102 |
| Depends on | P-102 (spike, ADR-0040 accepted), P-107 (`Value(&x)` address of a var, Q457), P-108 (generic Go struct types: `huh.NewSelect[T]`, Q458..Q460). Not needed any more: P-103..P-106 |
| Route | scout |
| Spec | ADR-0040 (decisions 1 to 6), ADR-0038 (all-inline rule: the DSL is not an ext source), docs/dev-setup.md and docs/release.md launcher sections |

## Goal
A small, clean Kotlin DSL over `charm.land/huh/v2` for the launcher's setup flows, a Rosé Pine theme, and the plain-mode contract of ADR-0040, so the launcher shows how a gokotlin application uses a large Go library.

## Scope
- in:
  - package `gokotlin.tui` in `launcher/src/main/kotlin/tui/` (no imports of launcher code):
    - `form { group { note(...); select<T>(title) { option(label, value) }; multiSelect; confirm(title, default); input(title) { validate { } } } }` returning holders with `.value`; groups, titles, descriptions, `inline`, filtering for long lists (the palette of P-102c uses `filtering(true)`);
    - `withSpinner(label) { work }` over `huh/spinner` (an action that throws is reported), `progress(total) { step -> }` as a `\r` line with Bubbles `progress.viewAs(p)` (Q462), the one-call helpers `select`, `confirm`, `input` for non-form code;
    - `class RosePine : Theme` (main + Dawn through `lightDark`, ADR-0040 section 4), `GOKT_THEME` override, a colourless theme for accessible mode / `NO_COLOR`;
    - `uiMode(env, stdin, stdout, flags)` and the flags `--plain`, `--yes` (= take defaults, separate), `--accessible`; every helper has the plain fallback of ADR-0040 section 2 inside it;
    - every workaround carries a `// Qnnn` comment (Q456 `!!` chains, Q457 copy-back of `Value`, Q461 throw-as-error validators, Q463 accessible mode); KDoc on all public declarations; `launcher/src/main/kotlin/tui/README.md` (usage, export notes)
  - `scripts/launcher-sync.sh` / `scripts/launcher-gen.go` (Q455): `require`s and `go.sum` from `launcher/go.mod`, copy `gen/gokotlin/tui/*.go` to `gokt/tui/` with the import path rewritten, `go.work` / `go.work.sum` consistent; `go 1.26.0`
  - the **size budget** in `scripts/check-launcher.sh` (`launcherCheck`): stripped `gokt` over 15 MB fails, measured with the exact command of ADR-0040 section 5; the unstripped size is printed
  - a hidden command `gokt tui-demo` showing every widget (the manual check, also on a light terminal)
  - docs: the guide page "Using a large Go library: huh" in `../gokotlinDocs/src/content/docs/guide/` with before / after (raw stubs vs DSL), samples verified by running them, `pnpm run publish`; `docs/release.md`, `docs/dev-setup.md`, `reference/agents.md` (flags), `start/install.md`
- out: the launcher features (P-102b, P-102c); the Bubble Tea DSL (P-109); publishing the DSL as a library (follow-up when wanted)

## Acceptance criteria
- [x] DSL compiles with the checkout's compiler; generated Go readable, `gofmt` / `go vet` clean, no hand patch anywhere
- [x] `select<Jdk>` with a Kotlin class and `select<String>`, `confirm`, `input` with validator, `note`, groups, spinner and progress run on a pty; the typed values reach the Kotlin holders (a test would fail on the copy of Q457); manual check described in the completion note
- [x] plain-mode fallbacks covered by launcher tests (`launcher/src/test`, kotlin.test): the `uiMode` table, defaults under `--yes`, no escape sequence in plain output; `launcherCheck` green and the byte-identical comparisons with the JVM CLI unchanged
- [x] size budget enforced: a deliberately raised value in a scratch run fails the gate
- [x] KDoc on every public declaration; the README of the package; guide page published
- [x] Definition of Done (CLAUDE.md) satisfied

## Spike findings (P-102, ADR-0040, Q444..Q463)
- Compiles today: forms of note / input / confirm, groups, validators (throw = error), `RosePine : Theme`, spinner action, `form.withAccessible`, `progress.viewAs`, `isTerminal(stdout!!.fd())`. Blocked: `Select` (P-108), reading values back (`Value` copies, P-107). The hand-written Go prototype of a `Select[Jdk]` form is `p102-spike/out-huh/gen/cmd/sel/main.go` (scratch `${CLAUDE_JOB_DIR}/tmp/p102-spike`): the Go the DSL must generate.
- Build the DSL layer against the raw stubs first for the pieces that compile (note, input, confirm, spinner, theme, plain mode, size budget, sync changes), so only `select` waits for P-107 / P-108.
- Measured: stripped binary 7.4 MB with huh (7.1 MB without), 27 modules, `go.sum` 34 modules.

## Completion note
- Date: 2026-12-07
- Summary: package `gokotlin.tui` in `launcher/src/main/kotlin/tui/` (`Mode.kt` uiMode / Ui / UiFlags, `Theme.kt` Palette / RosePine / NoColorTheme, `Fields.kt` Answer holders and the select / multiSelect / confirm / input / note items, `Lines.kt` plain line prompts, `Tui.kt` form / group / helpers / withSpinner / progress, `README.md`); no import of launcher code, KDoc on every public declaration, every workaround marked `// Qnnn`. Global switches `--plain`, `--yes` / `-y`, `--accessible` before the command (`parseGlobalFlags` in `Main.kt`, with `--no-download`); usage and `--help` texts unchanged (the switches are documented in the docs, not in the table that is compared with the JVM CLI). Hidden `gokt tui-demo` (`TuiDemo.kt`). Build chain: `launcher/go.mod` (`go 1.26.0`, exact pins of ADR-0040, 27 modules) and `go.sum`; `scripts/launcher-sync.sh` writes `gokt/go.mod` from them, copies `go.sum`, copies `gen/gokotlin/tui/*.go` to `gokt/tui/` with the import path rewritten, fails `--check` / rewrites `launcher/go.mod` + `go.sum` when the build changed them (Q455); `go.work.sum` is maintained by `go`. Size budget in `scripts/check-launcher.sh`. Tests `launcher/src/test/kotlin/TuiTest.kt` (9 tests). Docs: guide page `guide/large-go-library-huh.mdx`, `guide/index.mdx`, `reference/agents.md`, `start/install.md`, `docs/release.md`, `docs/dev-setup.md`, ADR-0040 amendment; `pnpm run publish` done.
- Deviations from ticket/spec (+ ADR link): ADR-0040 amendment "P-102a". (1) The helpers are members of `Tui` (`tui.form { }`, `tui.withSpinner`), not top-level, so that streams, environment and the decision are parameters and there is no top-level state. (2) `form { }` / `group { }` return what their block returns, which is how the holders leave the lambda. (3) `select` runs over option indexes (`Select<Int>`) and `multiSelect` is `MultiSelect<Int>` with a `MutableList<Int>`: a generic Kotlin class cannot implement `Accessor<T>` (Q464); options are spelled out for 1 to 16 (Q465). (4) A validator returns `errors.New(msg)` instead of throwing: a throw is a panic of the form (Q461 corrected). (5) `withSpinner` / `progress` take `() -> Unit`, the value forms are `withSpinnerResult` / `progressResult` (Q466). (6) `progress(total, label) { p -> p.set(n) }` hands a `Progress` handle instead of being called per step. (7) Measured stripped size is 9.5 MB, not 7.4 MB (the spike only imported the packages); budget unchanged. (8) `GOKT_SIZE_BUDGET_MB` env override of the budget, for the scratch proof only.
- Findings / open questions added to docs/open-questions.md: Q455 resolved; Q456 comment pointer; Q461 corrected; Q463 two more traps (one scanner per prompt, accessible errors ignored); new Q464 (generic Kotlin class implementing a Go interface), Q465 (spread of Go struct values, slice-of-struct results), Q466 (`Unit` type argument of a function type); new ticket P-115 for Q464 / Q465.
- Verification: `./gradlew :cli:installDist`, `./gradlew launcherSync`, `./gradlew launcherCheck` (OK; size: stripped 9593095 bytes, unstripped 14078588 bytes, budget 15 MB), `./gradlew check` (BUILD SUCCESSFUL, 317 golden + 9 passed), `(cd gokt && gofmt -l . && go vet ./...)` clean. `GOKT_SIZE_BUDGET_MB=5 scripts/check-launcher.sh` fails: `check-launcher: FAIL: the stripped launcher is 9593095 bytes, over the budget of 5 MB`. Negative test: a copy of the confirm value (`var copy = answer.value; .value(copy)`) makes `TuiTest` fail (`expected:<true> but was:<false>`), restored. Manual pty check (`/tmp/pty2.py`-style driver over `pty`): `gokt tui-demo` returns `jdk=/home/user/.sdkman/candidates/java/25.0.1 25.0.1`, `shell=fish`, `tools=go,dlv,gradle`, `confirm=false`, `name=abc` (empty name refused with the validator message first); `--plain` prints numbered lines and no ESC byte; `--yes </dev/null` prints the defaults; `GOKT_THEME=light|dark` change the iris colour (`144;122;169` / `196;167;231`), `NO_COLOR=1` emits no colour sequence; Ctrl+C exits 130 with `gokt: user aborted`. A real light terminal was not available.
