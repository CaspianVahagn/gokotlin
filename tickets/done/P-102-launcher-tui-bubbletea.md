# P-102 · Native `gokt` launcher setup UI on charmbracelet huh (proof of concept): spike, ADR, plan

> **Owner direction 2026-12-07 (after the first spike):** huh instead of a hand-built Bubble Tea DSL (the launcher is a setup flow); goals: (1) a complex third-party Go library exposes gokotlin's shortcomings, (2) a feature-rich UI through a simple Kotlin DSL. The Bubble Tea path became the showcase ticket P-109. Requirements 2 and 3 below read "huh" and "DSL over huh" now; ADR-0040 is the current text.

| Field | Value |
|---|---|
| Stage / WP | post-POC (owner request 2026-12-07); umbrella of P-102a..c |
| Depends on | P-51 / ADR-0033 (native launcher), S5-08 (Kotlin classes implementing Go interfaces), S5-04 stubs, P-80 (Go generics), P-99 (Go-native concurrency) |
| Route | research -> ADR-0040, then P-102a..c |
| Spec | ADR-0033, docs/dev-setup.md (launcher), docs/release.md "The native launcher", docs/ide.md (Gradle plugin tasks) |

## Goal
Show that a real, pretty terminal UI can be written in gokotlin: the native `gokt` launcher (still a gokotlin application in `launcher/`, generated Go committed in `gokt/`) uses Charm's Bubble Tea (+ Lip Gloss, Bubbles) through a Kotlin DSL, and gains JDK discovery with a choice, project readiness checks, and a Gradle-aware command surface. Colour scheme: Rosé Pine.

## Owner requirements (2026-12-07; ticket approved as written 2026-12-07)
1. The launcher stays a gokotlin application (Kotlin sources in `launcher/`, `./gradlew launcherSync`, gate `launcherCheck`).
2. Bubble Tea is the TUI toolkit; prompts, spinners, progress bars and lists are pretty; colours from Rosé Pine.
3. A Kotlin DSL over Bubble Tea makes the TUI code attractive. For now it lives in the launcher, but it is designed to be exported later as its own library (no launcher types in it, own package).
4. JDK discovery before any download: SDKMAN, mise, asdf and other managers are checked; the user chooses which JDK to use (P-102b).
5. Helpers for the Gradle plugin: list commands and tasks with documentation (incl. api tasks and **custom registered tasks**), generate stubs etc., in harmony with the Gradle tasks (P-102c).
6. In a project directory, `gokt` checks the Gradle wrapper, mise config and Gradle for readiness (P-102c).
7. Standalone setup keeps working: `gokt init`, `run`, `build` without Gradle as today.

## Research step (this ticket)
- **Spike:** a minimal Bubble Tea program in gokotlin (a `Model` class implementing `tea.Model`: `init`, `update` with `when (msg) { is KeyMsg -> ... }`, `view`; a spinner and a progress bar from Bubbles; Lip Gloss styles), built with the checkout's compiler. Record every interop gap (type switches on Go message types, `tea.Cmd` = `func() tea.Msg`, Go generics in Bubbles, value receivers, method values, multiple results of `Update`) as Q rows, with a ticket where it blocks.
- **Versions:** Bubble Tea / Lip Gloss / Bubbles major version (v2 if stable and bindable), module paths, Go version requirement within the supported range (ADR-0034).
- **ADR-0040** "Launcher TUI on Bubble Tea":
  - third-party Go dependencies in the `gokt` module (today it requires only `rt`): size of `go install`, licences (MIT, compatible with Apache-2.0, ADR-0035), pinning, `go.sum` committed;
  - **plain mode**: no TTY, `CI`, `NO_COLOR`, `TERM=dumb`, `--plain` / `--yes` give today's line output, byte-identical where `launcherCheck` compares the launcher with the JVM CLI (`init` texts, `build`/`run`/`bind`/`clean` output and exit codes); the TUI is an addition, never the only path;
  - DSL shape and package (`gokotlin.tui` in `launcher/src/main/kotlin/tui/`), exportability rules (no launcher imports, all public API documented, could later move to `stdlib/ext/tui` (ADR-0038) or its own module);
  - Rosé Pine palette as the one theme, with Rosé Pine Dawn for light terminals (Lip Gloss adaptive colours).
- Split confirmed: P-102a (DSL + theme), P-102b (JDK discovery), P-102c (project doctor + Gradle integration); adjust the sub-tickets with what the spike finds.

## Rosé Pine palette (reference)
| Role | Main | Dawn (light) |
|---|---|---|
| base | `#191724` | `#faf4ed` |
| surface | `#1f1d2e` | `#fffaf3` |
| overlay | `#26233a` | `#f2e9e1` |
| muted | `#6e6a86` | `#9893a5` |
| subtle | `#908caa` | `#797593` |
| text | `#e0def4` | `#575279` |
| love (errors) | `#eb6f92` | `#b4637a` |
| gold (warnings) | `#f6c177` | `#ea9d34` |
| rose | `#ebbcba` | `#d7827e` |
| pine (success) | `#31748f` | `#286983` |
| foam (info, links) | `#9ccfd8` | `#56949f` |
| iris (accent, selection) | `#c4a7e7` | `#907aa9` |

## Acceptance criteria
- [x] spike program runs (`go run` of the generated Go) with a spinner, a progress bar and a key-driven list; generated Go committed nowhere (scratch), findings as Q rows
- [x] ADR-0040 written and accepted by the owner (dependencies, plain mode, DSL package, theme)
- [x] P-102a..c updated with the spike's findings before they start

## Completion note
- Date: 2026-12-07
- Status: done. ADR-0040 accepted by the owner on 2026-12-07 ("explorative anyways"); P-102a..c may start once P-107 / P-108 are done.
- Summary: two spikes in the scratch directory `${CLAUDE_JOB_DIR}/tmp/p102-spike` (nothing in the repository). **Spike 1** (Bubble Tea v2 directly, projects `tui`, `tui2`): spinner, progress, key-driven list, Rosé Pine styles, a `TuiModel` DSL base class; built and ran after three hand patches of the generated Go; findings Q444..Q455, now the input of P-109. **Spike 2** (`charm.land/huh/v2` v2.0.3, project `huh`): forms with note / input (validator) / confirm / groups, a Kotlin `RosePine : Theme`, `huh/spinner` with an action, `withAccessible`, a progress line with `progress.viewAs`; compiled, `go vet` clean, ran on a pty. **Blocked:** `Select[T]` / `Option[T]` / `Accessor[T]` (generic Go struct types as values, P-108) and reading values back (`Value(&x)` is a copy of the Kotlin var, silent, P-107); a hand-written Go `Select[Jdk]` prototype works and is the target. Findings Q456..Q463. ADR-0040 (rewritten, Proposed) decides: huh v2.0.3 and the Charm v2 line with exact pins (`go 1.26.0`, 26 third-party modules, stripped binary 7.4 MB vs 7.1 MB, MIT / BSD-3); plain mode with `--plain` and `--yes` (take defaults) separate and a narrow role for huh accessible mode; the thin DSL `gokotlin.tui` (`form { group { select / confirm / input / note } }`, `withSpinner`, `progress`) with `// Qnnn` on every workaround; Rosé Pine / Dawn as a huh `Theme`; a 15 MB stripped-size budget in `launcherCheck`; the guide page "Using a large Go library: huh".
- Deviations from ticket/spec (+ ADR link): the toolkit changed from a Bubble Tea DSL to huh by owner direction; ADR-0040 keeps its file name `0040-launcher-tui-bubbletea.md`. Spike output is not committed (scratch).
- Findings / open questions added to docs/open-questions.md: Q444..Q463. Tickets: P-107, P-108 (block P-102a); P-103, P-104, P-105, P-106 (standalone, dependencies of P-109; P-105 kept for the silent wrong match); P-109 (Bubble Tea showcase); P-110 (Q449), P-111 (Q456), P-112 (Q451), P-113 (Q452), P-114 (Q453). P-102a rewritten around huh; P-102b / P-102c adjusted (JDK choice = select form, palette = filterable select).
- Verification: scratch project `huh`: `gokt-jvm bind`, `gokt-jvm build` (forms, theme, spinner, progress compile; `Select` errors as recorded), `huh-build.sh` (one sed: `Value(&x)`; gofmt, `go vet`, `go build`), pty run `python3 -I pty-run.py './huh-bin 2>&1' 0.8:x 0.3:\r 0.3:y 0.5:\r 0.5:\r 3:\r` (form, spinner, bar, final `xtrue`), accessible run `printf 'bob\ny\n' | ./huh-acc`, hand Go prototype `sel-bin` on the pty (`/b 25.0.1 z`), size copy `size/gokt` with huh (11.2 MB / 7.4 MB stripped, five-target `go build`). Not run: `./gradlew goldenTest`, `check`, `launcherCheck` (no product code changed).
