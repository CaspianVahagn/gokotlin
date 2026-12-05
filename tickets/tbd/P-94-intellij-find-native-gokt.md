# P-94 · IntelliJ plugin: find gokt, go and dlv outside the shell PATH, configurable in the settings

| Field | Value |
|---|---|
| Stage / WP | post-POC (IntelliJ plugin) |
| Depends on | S8-09, P-51, P-86 |
| Route | scout |
| Spec | docs/ide.md, intellij-plugin/src/main/kotlin/gokotlin/intellij/GoktSettings.kt, GoktLaunch.kt |

## Goal
Run and Debug of a gokotlin project work in IntelliJ right after `install.sh` / `go install`, also when the IDE is started from the desktop; each of the three tools is detected, and can be set by hand in Settings | Tools | gokotlin.

## Problem
- An IDE started from the desktop has no login-shell PATH: `~/.local/bin` (`install.sh`), `~/go/bin` (`go install`, `dlv`), a Go below `/usr/local/go/bin` or a mise/asdf install are missing.
- `gokt`: `GoktSettings.resolveGokt` with an empty setting tries a checkout's `cli/build/install/gokt/bin/gokt-jvm` above the project, then the bare name `gokt`. Reported 2026-12-05: `Cannot run program "gokt" (in directory "/home/caspian/development/kotlin/gokt_playground/playground"): Exec failed, error: 2 (No such file or directory)`.
- `go`, `dlv`: `gokt` (native and JVM) finds them on PATH only (`dlv` also in `$(go env GOPATH)/bin`, `cli/.../Debug.kt`), and the plugin passes its own PATH. With `gokt` found, Run fails next at "go is not on PATH", Debug at "dlv (Delve) not found".

## Scope
- in: settings `gokt executable`, `go executable`, `dlv executable` (application level; empty = detect). Each field shows what detection found (path and version) as its placeholder or comment, and a "Detect" / test button checks a typed path (`gokt --version`, `go version`, `dlv version`).
- in: detection order, first executable wins:
  - `gokt`: setting; PATH (`PathEnvironmentVariableUtil.findInPath`); `$GOKT_INSTALL_DIR`; `~/.local/bin/gokt`; `$GOBIN`; `$GOPATH/bin` / `~/go/bin`; a checkout's `cli/build/install/gokt/bin/gokt-jvm` above the project.
  - `go`: setting; PATH; `$GOROOT/bin`; `/usr/local/go/bin`, `/usr/lib/go/bin`, `/opt/homebrew/bin`, `/usr/local/bin`; `~/sdk/go*/bin` (newest); mise and asdf installs (`~/.local/share/mise/installs/go/*/bin`, `~/.asdf/installs/golang/*/go/bin`, newest); Windows: `C:\Program Files\Go\bin`.
  - `dlv`: setting; PATH; `$GOBIN`; `<go env GOPATH of the detected go>/bin`; `~/go/bin`; mise installs.
- in: the launch passes the result on: the command is the resolved `gokt`; the directories of the resolved `go` and `dlv` are put in front of `PATH` of the `gokt` process (no `gokt` change needed). The JAVA_HOME fallback stays for `gokt-jvm` only (the native `gokt` finds or downloads its JDK).
- in: when a tool is not found, one error (balloon with an "Open Settings" action, and the run console) that names the tool, the places searched and the fix (`install.sh` line, https://go.dev/dl/, `go install github.com/go-delve/delve/cmd/dlv@latest`); `dlv` is only required for Debug.
- in: stale texts: the settings comment names `cli/build/install/gokt/bin/gokt` (the code looks for `.../gokt-jvm`), `GoktLaunch` says "gokt is a JVM program".
- out: the Gradle run configurations of the scaffold (`goktRun`, `goktDebug` through Gradle): they use the Gradle daemon's PATH and already name a missing tool (`requireOnPath`, `DLV_HINT`); the plugin could set the Gradle environment later, own ticket if needed.
- out: changing how `gokt` itself looks for `go` / `dlv`.

## Deliverables
- `intellij-plugin/src/main/kotlin/gokotlin/intellij/GoktSettings.kt` – three paths, settings UI with detection results
- `intellij-plugin/src/main/kotlin/gokotlin/intellij/GoktTools.kt` (new) – detection of `gokt`, `go`, `dlv`, testable without the IDE (home, env and file system passed in)
- `intellij-plugin/src/main/kotlin/gokotlin/intellij/GoktLaunch.kt` – PATH and command from the detection
- `docs/ide.md` – the settings and the detection order

## Acceptance criteria
- [x] unit tests of the detection order for each tool (temp dirs standing in for `~/.local/bin`, `~/go/bin`, `/usr/local/go/bin`, mise installs, a checkout; setting beats PATH beats fallbacks)
- [x] unit test: the launch command line has the resolved `gokt` and the `go` / `dlv` directories in front of PATH
- [ ] manual check, IDE started from the desktop, `gokt` in `~/.local/bin`, `go` and `dlv` not on the desktop PATH: Run prints the program output, Debug stops at a breakpoint; noted in the completion note
- [x] with a tool missing (unit-tested message; balloon and console wiring not exercised in a running IDE): the error names the tool, the places searched and the fix; Run works without `dlv`
- [x] `./gradlew -p intellij-plugin test` green; `docs/ide.md` updated

## Completion note (2026-12-05, partial: manual check open)
- New `GoktTools.kt` (pure detection with injectable PATH, env, home, OS flag, system Go dirs and `go env GOPATH` lookup; version dirs compared by number; result carries the places searched). `GoktSettings` has `goktPath`, `goPath`, `dlvPath`; the settings UI shows the detected path and version as placeholder and has a Test button (off the EDT). `GoktLaunch.commandLine` takes the resolved `go`/`dlv`, puts their dirs in front of PATH, JAVA_HOME fallback only for `gokt-jvm`. `GoktRunState` resolves the tools (dlv only for Debug); a missing tool throws `GoktToolMissingException` (new `GoktToolMissing.kt`), which `GoktProgramRunner` turns into one balloon with "Open Settings" (notification group `gokotlin` in plugin.xml) plus the text in the Run window. `docs/ide.md` updated.
- Decisions: a non-empty setting that is not an executable file is an error and does not fall back; `resolveGokt` was removed (replaced by `GoktTools.findGokt`).
- Verification: `mise exec -- ./gradlew -p intellij-plugin test` green (GoktToolsTest 12 tests).
- Open: the manual check with a desktop-started IDE (gokt in `~/.local/bin`, go and dlv not on the desktop PATH: Run output, Debug stops at a breakpoint) is not done. Ticket stays in tbd/.
