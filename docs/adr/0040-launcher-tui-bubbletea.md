# 0040 · Launcher setup UI on huh, with a Kotlin DSL `gokotlin.tui`

(File name kept from the first draft, `0040-launcher-tui-bubbletea`; the title above is the decision. The Bubble Tea path of the first draft moved to P-109.)

## Status

Accepted (owner, 2026-12-07; P-102). Owner direction: huh instead of a hand-built Bubble Tea DSL, Bubble Tea kept as a showcase ticket P-109; the decisions are explorative and may be amended by P-102a..c.

## Date

2026-12-07

## Context

The native `gokt` (ADR-0033, P-51) is a gokotlin program (`launcher/`, generated Go committed as the module `gokt/`). Its output today is plain lines (`gokt: downloading ...`). The owner wants a pretty setup flow in it: choose a JDK, confirm a download, enter a value, wait on a spinner, see a progress bar, in Rosé Pine colours (P-102b: JDK choice before any download; P-102c: project checks and a command palette). The launcher is mostly a *setup flow*, not a fully interactive TUI: that is what Charm's `huh` (forms and prompts on top of Bubble Tea) is for. Standalone use (`gokt init`, `run`, `build` without Gradle) and the gate `launcherCheck` (byte-identical output against the JVM CLI) stay.

Owner goals for this work (2026-12-07):

1. **Use a fairly complex third-party Go library from gokotlin to expose gokotlin's shortcomings** and show where the compiler, the binder and the runtime can be optimised. Every gap is a Q row and, where it matters, a ticket.
2. **A feature-rich UI through a simpler Kotlin DSL.** The Go library is large; the Kotlin code the launcher author writes should be small and clean.

The launcher is the "live by example" showcase of how gokotlin builds its own CLI. A larger binary is fine within reason (a budget is part of the decision, section 5).

This ADR is the result of two spikes in a scratch directory (`p102-spike`, not in the repository): the first with Bubble Tea v2 directly (projects `tui`, `tui2`), the second with huh (project `huh`), both built with the checkout's compiler and run on a pseudo terminal.

## Spikes: what was built and what it showed

### Spike 2 (huh): the chosen path

`charm.land/huh/v2` v2.0.3 exists and is stable (v2.0.0 to v2.0.3; the v1 line `github.com/charmbracelet/huh` v1.0.1 is on Bubble Tea v1). It is built on Bubble Tea v2 / Lip Gloss v2 / Bubbles v2, the same modules as the first spike, so the huh path takes v2.

Built in Kotlin, `gokt build`, `go vet` clean, run on a pty:

| Piece | Result |
|---|---|
| `newForm(newGroup(newNote(), newInput(), newConfirm()))`, `title`, `description`, `run()` | compiles and runs; groups, next / back, confirm toggle work |
| `newInput().validate { s -> ... }` | works; a failing validator **throws** (`throw IllegalArgumentException("empty")` becomes the `error`, `rt.ErrorOf`); `GoError` has no public constructor (Q461) |
| `Value(&x)` with a Kotlin `var`, a property, a holder field | **compiles, silently wrong:** `Value(rt.Ptr(name))` points at a copy, the variable never changes (Q457) |
| `NewSelect[T]` / `NewOption[T]` with `String` and with a Kotlin class `Jdk` | **does not compile** (Q458, Q459, Q460) |
| `Accessor[T]` as the pointer-free alternative to `Value` | a Kotlin class `Str : Accessor<String>` compiles; passing it is `unsupported ... parameter type` (Q460) |
| custom `huh.Theme`: `class RosePine : Theme { override fun theme(isDark: Boolean): Styles? }`, building on `themeBase(isDark)`, `s.focused.title = s.focused.title.foreground(iris).bold(true)`, `lightDark` colours | works, the focused title is Rosé Pine iris on the pty (Q461) |
| `huh/spinner`: `spinner.new().title("...").action { sleep(1.seconds) }.run()` | works |
| `form.withAccessible(true)` | answers read as lines from stdin, works with a pipe and **no TTY**; writes theme escape sequences anyway; `spinner.run()` needs `withAccessible(true)` too (Q463) |
| progress bar | huh has none; the spinner title is fixed. Bubbles `progress.new(...).viewAs(p)` is a pure string: `print("\r" + bar.viewAs(p))` from the loop works without a Bubble Tea program (Q462) |
| hand-written Go prototype of a `Select[Jdk]` form (`gen/cmd/sel`) | works on the pty; it is the target of the compiler fix (P-108) |

Result: forms of `Note` / `Input` / `Confirm` / spinner / theme / progress compile, and `Select` (the most important widget: the JDK choice) is blocked by **P-107** (silent `Value` copy) and **P-108** (generic struct types). That is the point of goal 1.

### Spike 1 (Bubble Tea v2 directly): now P-109

A Kotlin `App : Model` with a spinner, a progress bar, a key-driven list, Lip Gloss Rosé Pine styles, a `TuiModel` base class and a `style { }` builder in a library package `gokotlin.tui` all compiled and ran, after three hand patches of the generated Go that stand for compiler gaps: import alias (`tea`, `uv`: Q444), `tea.Cmd` in override signatures (Q445), value type cases (`case tea.KeyPressMsg`, silently never matching with `*`: Q446). The findings (Q444..Q455) and the scratch projects move to **P-109** (Bubble Tea showcase), which depends on P-103, P-104, P-105 (P-106 for layout) and is not part of the launcher.

## Shortcomings and their tickets

Every Q row of this exercise. "Huh path" says whether it affects the launcher.

| Q | Gap | Huh path | Status |
|---|---|---|---|
| Q444 | no import alias when package name differs (`tea`, `uv`) | no (`huh`, `spinner`, `lipgloss` match their paths) | ticket **P-103** (dep. of P-109) |
| Q445 | defined Go func type (`tea.Cmd`) in override signatures | no | ticket **P-104** (dep. of P-109) |
| Q446 | `is T` is `case *T`, Go holds `T`: silent wrong match | no message switch in huh | ticket **P-105**, kept for correctness (dep. of P-109) |
| Q447 | named empty interface (`Msg`) not usable as `Any` | no | **P-105** |
| Q448 | `Cmd` / `Msg?` nullability, nil `Cmd` | no | **P-104** |
| Q449 | callbacks with a struct parameter (`tea.Tick`) | no | ticket **P-110** |
| Q450 | typed Go constants not bound (`Position`, `time.Millisecond`) | no | ticket **P-106** |
| Q451 | `rt.Ptr` builder chains | yes, in the huh theme and Lip Gloss styles (readability only) | ticket **P-112** (optimisation) |
| Q452 | `rt.Pair` / wrapper for two-result overrides | no (no `Update` override) | ticket **P-113** (optimisation) |
| Q453 | `Array.contains`, `StringBuilder(String)`, nullable `os.stdout` | possibly in launcher code | ticket **P-114**; `!!` stays |
| Q454 | Bubble Tea without a TTY throws | yes: `form.run()` without a terminal | won't fix: the launcher checks first (plain mode, section 2) |
| Q455 | `launcher-sync.sh` / `go.sum` / library package copy | yes | done inside **P-102a** |
| Q456 | fluent builders return `X?`: `!!` chains and `rt.NotNil` nests | yes, every form | ticket **P-111**; the DSL hides the `!!` meanwhile |
| Q457 | `Value(&x)` is `Value(rt.Ptr(x))`, a copy: **silent** | yes, blocks | ticket **P-107** (blocks P-102a) |
| Q458 | generic Go struct results / receivers (`Select[T]`, `Option[T]`) unsupported | yes, blocks `Select` | ticket **P-108** (blocks P-102a) |
| Q459 | generic type missing `: Field` (binder skips generics), hand stubs refused | yes, blocks `Select` in a group | **P-108** |
| Q460 | generic interface parameter (`Accessor[T]`) unsupported | yes | **P-108** |
| Q461 | what works (validators by `throw`, `Theme` class, spinner, nested style fields) | yes | no gap; documented |
| Q462 | no progress bar in huh | yes | won't fix: `progress.viewAs` from the loop |
| Q463 | accessible mode behaviour | yes | decided in section 2 |

Method values, variadic options, a Kotlin class implementing a Go interface (`Theme`, `Item`), multiple results, generic *functions* (`key.Matches[Key]`, `NewOption[T]` as a call) are not gaps: they compiled.

## Decision

### 1. Dependencies, versions, licences (re-measured for huh)

**Decision: `charm.land/huh/v2` v2.0.3** on the v2 line, pinned exactly in `launcher/go.mod` and the generated `gokt/go.mod`, with the modules the DSL names directly:

| Module | Version | Used for | Licence |
|---|---|---|---|
| `charm.land/huh/v2` | v2.0.3 | forms, select / confirm / input / note, `spinner` | MIT |
| `charm.land/lipgloss/v2` | v2.1.1 | colours, the theme | MIT |
| `charm.land/bubbles/v2` | v2.2.2 | `progress` (`viewAs`) | MIT |

`charm.land/bubbletea/v2` v2.2.0 comes in through huh. The v1 line (`github.com/charmbracelet/huh` v1.0.1 with Bubble Tea / Lip Gloss v1) works the same way for the DSL, but it is the old API and a second Charm major next to the showcase P-109; not chosen.

- **Go range:** huh v2 says `go 1.25.8`, Bubble Tea / Lip Gloss / Bubbles / ultraviolet say `go 1.26.0`, so `gokt/go.mod` becomes `go 1.26.0`, the ADR-0034 floor (precedent: ADR-0034 allows `go 1.26.0` where a dependency needs it). A Charm release that needs `go 1.27` is not taken until ADR-0034 moves. Builds for linux/amd64, linux/arm64, darwin/amd64, darwin/arm64 and windows/amd64 (the five targets of `scripts/github-release.sh`) were checked with `go build`.
- **Measured** (scratch copy of `gokt/` with `huh`, `huh/spinner`, `bubbles/progress`, `lipgloss` imported):

| | today | with huh |
|---|---|---|
| modules in `go.mod` | 1 (`rt`) | 27 (26 third-party: 3 direct, 23 indirect) |
| `go.sum` | none | 34 modules |
| binary linux/amd64 | 10.6 MB | 11.2 MB (+0.6 MB) |
| binary, `-ldflags='-s -w'` | 7.1 MB | 7.4 MB (+0.3 MB) |
| cold `go build` | not measured | 7.5 s on 8+ cores |
| module zips fetched once | 0 | about 6 MB (`x/sys` 2 MB is the largest) |

  The Bubble Tea direct path of spike 1 measured the same within 0.1 MB: huh adds almost nothing over the Charm modules it sits on.
- **Licences:** the 26 third-party modules are MIT (including `catppuccin/go`, `dustin/go-humanize`, `mitchellh/hashstructure`, all Charm modules) except `atotto/clipboard`, `golang.org/x/sync` and `golang.org/x/sys` (BSD-3). All are compatible with Apache-2.0 (ADR-0035); the licence texts stay in the module cache and the Go proxy, as for `bind/` with `golang.org/x/tools`.
- **Pinning:** exact versions in `require`, `go.sum` committed in `gokt/` and `launcher/`, bumps only by a ticket (`launcherSync` + the DSL tests). `ultraviolet` (a Bubble Tea dependency) is on an untagged pseudo-version, so a plain `go get -u` moves it. `go install github.com/.../gokt@vX.Y.Z` verifies the modules against the checksum database and ignores `replace` / `go.work`; the module must build from its own `go.mod`.
- **Build chain (Q455):** `scripts/launcher-sync.sh` writes `gokt/go.mod` with a `printf` that requires only `rt`. P-102a changes it to take the `require`s from `launcher/go.mod`, copy `go.sum`, copy the generated DSL package `gen/gokotlin/tui/*.go` to `gokt/tui/` with the import path rewritten (the spike showed a library package is generated next to the program), and keep `go.work` / `go.work.sum` consistent. `launcherSync` and `launcherCheck --check` need the module cache (network once); the download tests of `launcherCheck` (local mirror) are unaffected.
- **Blocked by P-107 and P-108** (Q457..Q460). P-102a starts when both are done; the DSL files can be written earlier, but not compiled for `Select`.

### 2. Plain mode: the UI is an addition, never the only path

**Decision.** Two separate switches, one decision function `uiMode(env, stdin, stdout, flags)` that nothing else in the launcher bypasses:

| Switch | Meaning |
|---|---|
| **`--plain`** (before the command, like `--no-download`; `GOKT_PLAIN=1`) | no huh, no spinner, no colours, today's line output |
| **`--yes` / `-y`** (`GOKT_YES=1`) | **take the defaults**: every prompt is answered with its default, with no prompt shown. It does not select plain output: on a terminal, `--yes` still shows the spinner and progress |

Plain output is also chosen automatically for: `CI` set and not `false` / `0`; `TERM=dumb`; stdout or stdin not a terminal (`x/term` `isTerminal(stdout!!.fd())`, compiled in the spike). `NO_COLOR` non-empty: the UI, without colours.

- **Plain output is today's output.** The lines of `init`, `clean`, `doctor`, `--version`, `--help`, the toolchain download lines and every message of a delegated command (`build`, `run`, `test`, `bind`, `debug`, `export`) are unchanged byte for byte, with the exit codes and the stdout / stderr split. `launcherCheck` runs with captured stdio, so it is always plain and its comparisons with the JVM CLI need no change. A unit test pins the decision table.
- **What the UI changes, only on a terminal:** (a) `gokt` without arguments opens the palette (P-102c; plain mode prints the usage, as today); (b) choices that do not exist today (the JDK choice, P-102b) are a select; plain mode takes the first JDK 25 in the documented order, else downloads (`--no-download` as before) and prints the same line as before; (c) the `gokt: downloading ...` lines become a spinner and a progress line; (d) `doctor` is styled. **A command typed with arguments (`gokt build`, `gokt run`) passes the output of the JVM CLI through unchanged in every mode**; only the toolchain phase before the JVM starts may show a spinner.
- **Prompts when no one can answer** (plain mode, no terminal, `--yes`): never block; take the default and print one line (`gokt: using JDK 25 at ... (non-interactive)`).
- **huh accessible mode** (`withAccessible(true)`, Q463) plays a narrow role: it is the prompt path for a user who asks for it (`--accessible` / `GOKT_ACCESSIBLE=1`, and automatically for `TERM=dumb` *with* a terminal stdin): plain numbered / line prompts for screen readers, no cursor movement. It works on a piped stdin as well, but it writes the theme's escape sequences, so the DSL gives it a colourless theme, and it is not used for `--plain` / CI (those never prompt). The spinner is `withAccessible(true)` there too.
- **No terminal, UI requested anyway:** `form.run()` without a terminal throws `bubbletea: error opening TTY` (exit 2, Q454), so the check above is not optional.
- **Colours** are emitted only in UI mode; plain output never has an escape sequence.

### 3. The DSL: package `gokotlin.tui` in `launcher/src/main/kotlin/tui/`, a thin builder over huh

**Decision.** Kotlin package `gokotlin.tui`, directory `launcher/src/main/kotlin/tui/`, generated Go package `tui` (copied to `gokt/tui/` by the sync, section 1). Rules for exportability, checked in review: no import of any launcher declaration; only `kotlin.*`, `gokotlin.*` and the `go.*` stubs of the Charm modules; KDoc on all public API; no top-level mutable state (the theme is a parameter with the Rosé Pine default); streams and environment come from parameters with the process as default; the plain fallback of every helper lives in the DSL.

The DSL is where gokotlin's shortcomings are *absorbed*: it is written in clean Kotlin, and any unavoidable workaround carries a `// Qnnn` comment naming the open row, so removing it after a fix is a search. Shape (the target; it compiles once P-107 and P-108 land, except where noted):

```kotlin
// raw stubs: what a user would write against huh (Q456: `!!` at every link, Q457: Value copies)
val form = newForm(newGroup(
    newNote()!!.title("gokt")!!.description("No JDK 25 on PATH"),
    newSelect<Jdk>()!!.title("Which JDK?")!!.options(newOption("Temurin 25 (download)", download))!!.value(choice),
    newConfirm()!!.title("Download 190 MB?")!!.value(ok),
)!!)
form!!.withTheme(RosePine())!!.run()

// the DSL
val answer = form {
    group {
        note("gokt", "No JDK 25 on PATH")
        val jdk = select<Jdk>("Which JDK?") {
            for (j in found) option(j.label, j)
            option("Download Temurin 25 into ~/.gokt", Jdk.download)
        }
        val ok = confirm("Download 190 MB?", default = true)
        val name = input("Project name") { validate { if (it.isEmpty()) "required" else null } }
    }
}                                             // jdk.value, ok.value, name.value after the form ran
withSpinner("Unpacking") { unpack() }         // huh spinner; an action that throws is reported
progress(total) { step -> download(step) }    // a line `\r` + bar.viewAs(p) (Q462)
```

- **Result holders:** `select`, `confirm`, `input` return a `Field<T>` holder with `.value` that the DSL binds to the huh field (through `Value(&holder.value)` once P-107 is done, through `Accessor[T]` once P-108 is done; whichever lands first, behind the same API). Until then the DSL keeps the holder and copies back after `run()` (`// Q457`).
- **Validators** are `(T) -> String?` (a message or null); the DSL turns a message into the `throw` that becomes the Go `error` (Q461).
- **Plain fallback inside each helper:** `select` / `confirm` / `input` take the default under `--yes` / plain / CI, ask a numbered line prompt only when `--accessible` is set or stdin is a terminal and `--plain` was given; `withSpinner` prints the old line; `progress` prints the old line. The launcher code never asks whether it is on a terminal.
- **Exportability.** The DSL needs classes (field holders, `RosePine : Theme`), so it cannot be an ADR-0038 ext source (all-inline). A later export is a gokotlin library module (`gokt export`, S6) or an ADR-0038 amendment; a follow-up ticket when the owner wants it. A Bubble Tea DSL is **not** in this package (it is P-109); the Rosé Pine palette may be shared (P-109 decides).

### 4. Theme: Rosé Pine as a huh `Theme`

**Decision.** One theme, `class RosePine : Theme` (spike: compiled and rendered), building on `themeBase(isDark)` and setting the focused / blurred styles of title, description, error, select cursor, option, buttons and the help line from the palette of P-102 (main for dark terminals, Dawn for light). Each role is `lightDark(isDark)(dawn, main)` (Lip Gloss v2 has no `AdaptiveColor` in the main package). huh calls `theme(isDark)` itself with the terminal background it queried, so the light variant needs no code of ours. Semantic roles: `error` = love, `warning` = gold, `success` = pine, `info` = foam, `accent` = iris, `muted`, `subtle`, `text`. The same palette colours the doctor output and the progress bar (`withColors(iris, foam)`). `GOKT_THEME=dark|light` overrides the detection (tests). In accessible mode and with `NO_COLOR` the colourless base theme is used. The light variant on a light terminal was not seen in the spike (no light terminal available); the first P-102a demo shows it.

### 5. Binary size budget, enforced by `launcherCheck`

**Decision.** `launcherCheck` fails when the stripped launcher is larger than **15 MB**, measured with exactly:

```
(cd gokt && go build -ldflags='-s -w' -o "$tmp/gokt" . && stat -c %s "$tmp/gokt")   # linux/amd64; wc -c on macOS
```

Today's measurements: 7.1 MB without the Charm modules, 7.4 MB with huh. The budget leaves room for the palette, the doctor and the task views to double the code without a surprise, and is the "within reason" guard against an accidental heavy dependency (a 100 MB binary for no reason). The number is a constant in `scripts/check-launcher.sh`; raising it is a one-line change that needs a note in this ADR. The unstripped size is printed, not enforced.

### 6. Docs: a guide page "Using a large Go library: huh"

Part of P-102a: a page in `../gokotlinDocs/src/content/docs/guide/` ("Using a large Go library: huh") with before / after: the raw stubs (`newInput()!!.title("Name")!!.value(name)`, the `Select<T>` limits) against the DSL, how to read a generated stub, the three workaround patterns (`!!`, throw-as-error, copy-back) and the Q rows still open, with every code sample verified by running it; published with `pnpm run publish`. It doubles as the user-facing record of goal 1.

## Consequences

- The `gokt` module gets 26 modules and a `go.sum`; the binary grows 0.3 to 0.6 MB; the first `go install` downloads about 6 MB more. `launcher-sync.sh` / `launcher-gen.go` change (Q455).
- **P-102a depends on P-107 and P-108** (compiler / binder work, goldens with local Go modules, no network). P-103 to P-106 no longer block it and remain as standalone tickets and dependencies of P-109; P-105 stays because a silent wrong match is a correctness bug.
- The generated Go of the launcher is more verbose than hand-written Charm code until P-111 (fluent nullability), P-112 (`rt.Ptr` chains) and P-113 land. It is committed and readable; the DSL hides the noise.
- A showcase of the complex interop target (P-109) stays in `tests/e2e`, so the Bubble Tea findings become a regression gate instead of a forgotten spike.
- Docs: `docs/release.md` (launcher dependencies, `go.sum`, the sync, the size budget), `docs/dev-setup.md`, `reference/agents.md` (`--plain`, `--yes`, `--accessible`, `CI`, `NO_COLOR`), `start/install.md`, the guide page; republished in P-102a..c.

## Alternatives considered

- **Hand-built Bubble Tea DSL for the launcher (the first draft, spike 1):** not rejected on merit, **moved to P-109** as a showcase. It compiled and ran, but it means the launcher author writes models, messages and a type switch for what is a setup flow, and it needs P-103 to P-105 (three compiler fixes, one of them a silent-failure bug) before it even compiles without hand patches. huh gives the widgets, the theme hook and an accessible mode, and the DSL over it is smaller. P-109 keeps the Bubble Tea path alive as the sandbox for complex interop and as an `e2eTest` regression gate.
- **Hand-rolled ANSI, no dependencies:** rejected: the owner wants a real library to exercise gokotlin (goal 1).
- **huh v1 (`github.com/charmbracelet/huh`) with Bubble Tea v1:** the same interop surface on the old API; a second Charm major next to P-109. Not chosen.
- **`tview` / `tcell`:** widgets without the Elm loop and without the Rosé Pine ecosystem; not what the owner asked.
- **A TUI binary separate from `gokt`, hand-written Go:** breaks "the launcher stays a gokotlin application".
- **The DSL as an ADR-0038 extension (`stdlib/ext/tui`):** not possible all-inline (classes); later through an export module or an ADR-0038 amendment.
- **Patching the generated Go in the sync script instead of fixing P-107 / P-108:** the `Value` copy is a *silent* failure; patching it in a release step would hide a real compiler gap, which is exactly what goal 1 is meant to expose.

## Amendments

### P-102a (2026-12-07): the DSL as built

- **Size (section 5):** with the DSL (`gokotlin.tui`: forms, select, multi-select, theme, spinner, progress, plain prompts) the stripped linux/amd64 launcher is **9.5 MB** (14.0 MB unstripped), measured by `launcherCheck` with the command of section 5; the 7.4 MB of the spike had only the imports. The budget stays 15 MB. `GOKT_SIZE_BUDGET_MB` overrides it for one run (proving that the gate fails), not for release.
- **Holders (section 3):** `Value(&holder.value)` (P-107) carries `input` and `confirm`; no copy-back after `run()` exists anywhere. A select runs over the *indexes* of its options (`Select<Int>`, `Value(&picked)`), because a generic Kotlin class cannot implement `Accessor<T>` (Q464) and `Value(*T)` of a Kotlin class is a diagnostic; `multiSelect` is `MultiSelect<Int>` with a `MutableList<Int>` (Go's `*[]int`). A spread of `Option<T>` structs is unsupported (Q465), so the options call is spelled out for 1 to 16 options. Ticket P-115 removed both (amendment below).
- **Validators (Q461 corrected):** a thrown exception in a validator is a panic of the form, not an error. The DSL returns `errors.New(message)` obtained through the stub (`catch (e: GoError)`).
- **Spinner and progress:** `withSpinner` / `progress` take a `() -> Unit` action; the value-returning forms are `withSpinnerResult` / `progressResult` (Q466). The progress line is `\r` + `bar.viewAs(p)`, a hand-drawn `[###---]` line with `NO_COLOR`, nothing in plain and accessible mode.
- **Accessible mode (Q463, two more findings):** huh creates a new `bufio.Scanner` per prompt, so only a reader that delivers one line per read answers more than one question (a terminal does, `printf 'a\nb\n' |` does not); `Form.runAccessible` ignores field errors, so it never ends with an error. `TuiException` comes from the full UI only (Ctrl+C: `user aborted`, exit 130).
- **Streams:** the interface draws on the stream it is given; the launcher passes stderr, because stdout carries the output of the delegated commands. `uiMode` looks at stdin and that stream.
- **Light theme:** `GOKT_THEME=light` was checked by the colour sequences of the pty output (`#907aa9` Dawn iris); a real light terminal was not available.

### P-115 (2026-12-07): selects with any `T`, any number of options

`class Answer<T> : Accessor<T>` and `select.options(*list.toTypedArray())` compile (ADR-0009 amendment P-115). The DSL has no `MAX_OPTIONS`, no index-based select: `SelectItem<T>` / `MultiSelectItem<T>` run a `Select<Choice<T>>` / `MultiSelect<Choice<T>>` whose value is the `Choice` (a Kotlin class, a pointer in Go: `comparable` for every `T`, which a bare Kotlin `T` is not) bound with `accessor(...)`, and `finish()` copies the chosen `value` into the public `Answer<T>`. The JDK choice of P-102b lists every JDK found.

### P-102c (2026-12-07): Gradle task discovery, palette, readiness

- **Task discovery: the plugin task `goktTasks`** (the recommendation above), with the text of `./gradlew tasks --all --console=plain` as the fallback for a build whose plugin predates it. `./gradlew -q --console=plain goktTasks` prints one JSON line `[{"name","group","description"}]` for every task of the project, realised from `project.tasks` when the task graph is built (a task input of type `Property<String>`, so the task is configuration-cache compatible and never touches the project at execution; the TestKit test registers a custom task with a quoted description, runs it with `--configuration-cache` twice and compares). The launcher takes the first output line that starts with `[`, so Gradle's own lines around it do not matter. The answer is cached in `build/gokt/tasks.json` with a fingerprint (the `gokt` version, size and modification time of the build files and `go.mod`); a stale fingerprint, `gokt tasks --refresh` or no cache runs Gradle once behind a spinner (`withSpinnerResult`; the plain line `gokt: reading the Gradle tasks (./gradlew goktTasks)` goes to stderr).
- **Palette = a huh select with filtering**, entries `Entry(name, group, summary, gradle)`: label `name  description` (name column 22 wide, description cut at 46 characters, `gokt help <name>` has the rest), the commands of the table first, then the tasks by group (`gokotlin` first, `other` last). huh starts a filtering select with the filter active, so typing filters at once. Enter ends the form; the entry then runs with its output streamed as plain pass-through (a Gradle task through `./gradlew`, a command as if typed, with an arguments question for the ones that need some: `init`, `run`, `export`). A palette needs a terminal or accessible mode, no `--yes` and a project: everything else prints the usage as before.
- **Plain mode** stays: `gokt` without a terminal prints the usage on stderr and exits 2; `gokt tasks`, `gokt tasks --json`, `gokt help <x>` and `gokt doctor` are line output without escape sequences (`Tui.paint` returns the text unchanged without colours); commands typed with arguments pass the JVM CLI output through; the readiness summary before `build` / `run` is shown only on a terminal.
- **Readiness** (`checkProject` in `Readiness.kt`) is plain files plus injected `go env GOVERSION` / JDK major, so the tests need no Go or JDK; every finding has a level (`ok` pine, `warn` gold, `FAIL` love, `--` muted), a hint and, where it is safe, a `Fix` (`go get rt`, the plugin version line, `gradle.properties`, `chmod +x gradlew`, stubs). `--fix` / `--yes` apply them (a confirm per fix on a terminal), then check again; a fix that ran and is still a finding is not run twice. Not fixed on purpose: a missing wrapper, mise pins, a plugin newer than the launcher.
- **Deviation from the ticket:** `gokt stubs` / `gokt bind` are not redirected to Gradle (their output is compared byte for byte with the JVM CLI by `launcherCheck`); `gokt sync` is the delegating command and `doctor --fix` regenerates stubs through `./gradlew goktStubs` when it can.
