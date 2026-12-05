# P-94 · IntelliJ plugin: "Cannot run program gokt" when IntelliJ is started from the desktop

| Field | Value |
|---|---|
| Stage / WP | post-POC (IntelliJ plugin) |
| Depends on | S8-09, P-51, P-86 |
| Route | drone |
| Spec | docs/ide.md, intellij-plugin/src/main/kotlin/gokotlin/intellij/GoktSettings.kt |

## Goal
Run and Debug of a gokotlin project work in IntelliJ right after `install.sh` or `go install`, without editing settings.

## Scope
- in: `GoktSettings.resolveGokt` with an empty setting tries a checkout's `cli/build/install/gokt/bin/gokt-jvm` above the project, then the bare name `gokt`. An IDE started from the desktop does not have the login shell's PATH, so `~/.local/bin` (default of `install.sh`) and `$(go env GOBIN)` / `~/go/bin` (`go install`) are missing and the run fails with `Cannot run program "gokt" (in directory ...): Exec failed, error: 2` (reported 2026-12-05). Look in: the setting, `PathEnvironmentVariableUtil.findInPath("gokt")`, `$GOKT_INSTALL_DIR`, `~/.local/bin/gokt`, `$GOBIN`, `$GOPATH/bin` / `~/go/bin`, the checkout's JVM CLI; when none exists, an error that names the places searched, the `install.sh` line and Settings | Tools | gokotlin.
- in: stale texts: the settings comment says `cli/build/install/gokt/bin/gokt` (the code looks for `.../gokt-jvm`), and `GoktLaunch` says "gokt is a JVM program" (the default is the native launcher since P-51, which finds or downloads its own JDK; keep the JAVA_HOME fallback only for `gokt-jvm`).
- out: `go` and `dlv` lookup (same PATH problem; the plugin already names a missing tool, see if the same fallback helps).

## Acceptance criteria
- [ ] unit test of the resolution order (temp dirs for `~/.local/bin`, `~/go/bin`, a checkout)
- [ ] IntelliJ started from the desktop with `gokt` only in `~/.local/bin`: Run prints the program output (manual check, noted in the completion note)
- [ ] the error message without any `gokt` names the searched paths and the fix
- [ ] `./gradlew -p intellij-plugin test` green
