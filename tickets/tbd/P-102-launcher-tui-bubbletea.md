# P-102 · Native `gokt` launcher as a Bubble Tea TUI (proof of concept): spike, ADR, plan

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
- [ ] spike program runs (`go run` of the generated Go) with a spinner, a progress bar and a key-driven list; generated Go committed nowhere (scratch), findings as Q rows
- [ ] ADR-0040 written and accepted by the owner (dependencies, plain mode, DSL package, theme)
- [ ] P-102a..c updated with the spike's findings before they start

## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
